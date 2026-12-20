<div align="center">

# KhataSync

### Your phone checks every supplier bill, counts the days, and tells you what to pay. Offline.

**Offline vernacular bill reconciliation and a 45-day MSME cashflow shield for Indian small businesses.**

![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![OCR](https://img.shields.io/badge/OCR-English%20%2B%20Hindi-blue)
![Mode](https://img.shields.io/badge/works-in%20Airplane%20Mode-success)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

*Built for the iQOO Builders Cup, FinTech and Commerce track.*

</div>

---

## The problem

A small trader or manufacturer in India gets three papers for every purchase:

1. a **Purchase Order** (what they asked for),
2. a **Delivery Challan** (what actually arrived), and
3. a **GST Invoice** (what the supplier is charging).

These are often crumpled, handwritten, or in Hindi and English on the same page. Matching them by hand is slow, so mismatches slip through: billed for 100 boxes, received 95; priced at ₹42, invoiced at ₹45. The shop pays the invoice and never recovers the difference.

There is a second, quieter problem. Under the **MSMED Act, 2006**, a buyer must pay a registered micro or small enterprise within **15 days** of accepting the goods, or within the agreed period when there is a written agreement (never more than **45 days**), or owe compound interest on the delay. Tracking that by memory means either paying late and owing interest, or paying too early and losing working capital.

Cloud tools exist, but many shop floors, godowns and trade markets have poor signal, and owners are rightly cautious about uploading their books.

## What KhataSync does

| Step | What happens | Where it runs |
|---|---|---|
| **Snap** | Photograph the PO, challan and invoice with the phone camera | On the phone |
| **Read** | Bundled ML Kit OCR reads Latin and Devanagari text, so English and Hindi bills both work | On the phone |
| **Understand** | An on-device language model turns the OCR text into structured JSON (vendor, GSTIN, items, totals) | On the phone |
| **Match** | A deterministic 3-way matcher compares PO vs challan vs invoice and flags quantity, rate and total mismatches with the rupee impact | On the phone |
| **Shield** | Counts days since invoice, shows days left on the 45-day MSMED limit, estimates statutory interest once overdue | On the phone |
| **Nudge** | Drafts a polite WhatsApp reminder for the supplier | On the phone |
| **Export** | Pushes the reconciled batch to a laptop over USB as Tally/TReDS-style CSV and JSON | Phone to laptop, no internet |

The matching and interest maths are plain code, not a model's guess, so the same bills always give the same answer and every number can be audited.

## Worked example (ships in the repo)

[`sample-data/sample_bills.json`](KhataSync-starter/KhataSync/sample-data/sample_bills.json) holds one realistic purchase from a packaging supplier:

| | PO-2026-104 | CH-882 (challan) | INV-2026-991 (invoice) |
|---|---|---|---|
| Corrugated Boxes 12x12, quantity | 100 | **95** (5 damaged, noted in Hindi) | **100** |
| Rate per box | ₹42 | ₹42 | **₹45** |
| Total with 18% GST | ₹4,956 | ₹4,708.20 | ₹5,310 |

KhataSync flags two problems on this one invoice:

- **Quantity:** billed 100, received 95. Impact: 5 × ₹45 = **₹225**.
- **Rate:** PO said ₹42, invoice says ₹45. Impact: 3 × 100 = **₹300**.

The demo screen also shows the invoice 48 days old, so it is 3 days past the 45-day limit and the app shows the estimated statutory interest alongside the mismatches.

## Architecture

```mermaid
flowchart TD
    A[CameraX capture] --> B[ML Kit OCR<br/>Latin + Devanagari, bundled]
    B --> C[LiteRT-LM on-device model<br/>structured JSON extraction]
    B -. no model on device .-> D[Regex fallback parser]
    C --> E
    D --> E[Deterministic 3-way matcher<br/>PO vs Challan vs Invoice]
    E --> F[MSMED 45-day engine<br/>days left + statutory interest]
    F --> G[Phone UI<br/>mismatches, deadlines, WhatsApp draft]
    F --> H[Office Kit exporter]
    H -->|USB: adb reverse tcp:8765| I[Laptop companion<br/>Flask server]
    I --> J[Tally / TReDS-style CSV + JSON]
```

No step needs the internet. OCR models are bundled in the app, and the language model is a file pushed to the device once.

### MSMED interest model

Implemented in [`ReconciliationEngine.kt`](KhataSync-starter/KhataSync/app/src/main/java/com/khatasync/domain/ReconciliationEngine.kt):

- Pay-by date: **15 days** from acceptance with no written agreement, or the agreed period capped at **45 days** with one. A written objection within 15 days of delivery moves the clock (see [`DueDateCalculator.kt`](KhataSync-starter/KhataSync/app/src/main/java/com/khatasync/domain/DueDateCalculator.kt)).
- Overdue interest: compounded monthly at **3 × the RBI bank rate**, taken as about 20.25% a year (a constant in the code, to be updated if the bank rate changes).
- Status: `MATCHED`, `WARNING` (5 days or fewer left) or `DISCREPANCY` (any mismatch).

> Interest figures are estimates to help a buyer plan payment. They are not legal advice.

## KhataSync for Paytm (credit module)

[`paytm-credit/`](paytm-credit) is a web prototype built on the same bill check for the Paytm Build for India AI Hackathon (Credit theme). It adds the MSMED pay-by clock with Sec 16 interest at 3× the RBI Bank Rate, a 43B(h) flag, a 30-day forecast of a shop's Paytm QR settlements, and a bill-sized credit offer that a partner lender would pay to the supplier. It runs with Python and FastAPI and has 25 tests. Run steps, a demo script and the API are in [`paytm-credit/README.md`](paytm-credit/README.md).

The pitch material is in `docs/`: [`CASE-STUDY.md`](docs/CASE-STUDY.md), [`IDEA-one-page.md`](docs/IDEA-one-page.md) and the deck ([PPTX](docs/KhataSync-for-Paytm-deck.pptx), [PDF](docs/KhataSync-for-Paytm-deck.pdf)).

## Project status

This is a hackathon build. Here is what runs today and what is still to do.

| Area | Status |
|---|---|
| 3-way matcher (quantity, rate, invoice total) | Working |
| MSMED 45-day timer and interest estimate | Working |
| WhatsApp reminder drafts (overdue and upcoming) | Working |
| Dual-script OCR engine (Latin + Devanagari, bundled) | Working, in code |
| Device telemetry HUD (thermal state, battery temperature, latencies) | Working |
| CSV export and USB sync to laptop companion | Working |
| Compose UI | Shows the sample reconciliation with the telemetry HUD |
| LiteRT-LM model extraction | Prompt and fallback ready; the engine call is the next task. Until then the **regex parser** reads bills |
| Live CameraX capture screen | Dependencies added; capture-to-OCR screen still to wire into the UI |
| Real-world accuracy testing on messy bills | Not done yet |

## Repository layout

The Android project and companion live in [`KhataSync-starter/KhataSync/`](KhataSync-starter/KhataSync).

```text
KhataSync-starter/KhataSync/
├── app/src/main/java/com/khatasync/
│   ├── MainActivity.kt                 # Compose UI: telemetry HUD + reconciliation cards
│   ├── data/Models.kt                  # BillDocument, LineItem, ReconciliationResult, telemetry
│   ├── ocr/VernacularOcrEngine.kt      # Offline Latin + Devanagari OCR
│   ├── ai/LocalLlmEngine.kt            # LiteRT-LM wrapper + regex fallback
│   ├── domain/ReconciliationEngine.kt  # 3-way matcher + MSMED 45-day engine
│   ├── telemetry/DeviceTelemetryMonitor.kt
│   └── bridge/OfficeKitExporter.kt     # CSV export + push to laptop
├── office-kit-companion/               # Flask server that receives batches over USB
├── sample-data/sample_bills.json       # PO + challan + invoice test scenario
├── scripts/push_model.sh               # adb helper to push the model file
└── gradle/libs.versions.toml           # dependency versions
```

## Getting started

**You need:** Android Studio with JDK 17, an arm64 Android phone (Android 8.0+), Python 3 for the optional laptop companion, and `adb`.

### 1. Build and run the app

1. Open `KhataSync-starter/KhataSync` in Android Studio and let Gradle sync.
2. Run on a connected phone.
3. The home screen shows the sample reconciliation straight away, with no model file needed.

If your toolchain uses Kotlin 2.2.x, lower the `litertlm` version in `gradle/libs.versions.toml` to `0.16.1`.

### 2. Add an on-device model (optional)

Download a `.litertlm` model (for example a Gemma or Qwen build from the Hugging Face `litert-community` page) and push it:

```bash
cd KhataSync-starter/KhataSync
chmod +x scripts/push_model.sh
./scripts/push_model.sh ./models/<your-model>.litertlm
```

Model files are git-ignored because they are large. With no model on the device, the app uses the regex parser and keeps working.

### 3. Run the laptop companion

```bash
cd KhataSync-starter/KhataSync/office-kit-companion
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
python sync_server.py
```

In another terminal, with the phone plugged in by USB:

```bash
adb reverse tcp:8765 tcp:8765
```

Tap **Sync Batch to Office Kit Companion** in the app. The laptop writes a timestamped `.json` and `.csv` into `exports/`. This works in Airplane Mode because the traffic goes over the USB cable.

## Design choices

- **Offline first.** A shop owner's purchase history stays on their phone.
- **Rules for money, models for reading.** The language model only turns messy text into fields. Every rupee figure comes from deterministic code.
- **Hindi and English together.** Devanagari OCR runs beside Latin OCR so mixed bills are read.
- **Gentle failure.** No model file, no laptop or a blurry photo degrades to a simpler path instead of crashing.
- **Visible device health.** Thermal state, battery temperature and latency are shown so on-device performance can be judged.

## Roadmap

1. Connect the LiteRT-LM engine so the model, not regex, extracts fields.
2. Camera screen with blur and thermal gating before OCR.
3. Fuzzy item matching, since suppliers often name the same item differently.
4. Correction screen so users can fix OCR mistakes before reconciling.
5. Persist bills in local storage and track many invoices per supplier.
6. Support for more Indian scripts and languages.

## Tech stack

Kotlin, Jetpack Compose, CameraX, ML Kit Text Recognition (Latin and Devanagari), LiteRT and LiteRT-LM, kotlinx.serialization, Python and Flask for the companion.

## License

MIT. See [LICENSE](LICENSE).

---

<div align="center">

Made by **Apoorv Chowdhary** for the iQOO Builders Cup.

</div>

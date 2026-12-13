# KhataSync

**Offline Vernacular Bill Reconciliation & 45-Day MSME Cashflow Shield**  
*Built for iQOO Builders Cup – India Edition (Dec 2026)*

KhataSync runs **100% offline on-device** (Airplane Mode ready). Indian MSMEs snap crumpled English/Hindi challans, purchase orders, and GST invoices on an Android smartphone to run local 3-way reconciliation, flag quantity/rate mismatches, track statutory **MSMED Act payment deadlines** (counted from delivery: 15 days with no written agreement, at most 45 days if agreed in writing), and export reconciled batches to a laptop dashboard via Office Kit / local bridge.

---

## Architecture (Zero-Cloud Pipeline)

```text
[CameraX Zero-Copy Frame]
        │
        ▼ (Thermal & Blur Gate)
[ML Kit Bundled OCR: Latin + Devanagari]  ──► 100% Offline, No Play Services Download
        │
        ▼ (Extracted Text)
[LiteRT-LM On-Device LLM (Gemma 4 E2B / Qwen 2.5)]  ──► Structured JSON Extraction
        │
        ▼
[Deterministic 3-Way Matcher + MSMED Pay-by Engine]  ──► PO vs. Challan vs. GST Invoice
        │
        ├──► On-Phone Alerts (WhatsApp/Legal Reminder Drafts + Thermal/Latency HUD)
        └──► Office Kit / Local Bridge ──► Tally / TReDS CSV & JSON Batch Sync
```

---

## Repository Structure

```text
KhataSync/
├── app/
│   ├── build.gradle.kts                  # LiteRT 2.3.0, LiteRT-LM 0.18.1, Bundled ML Kit OCR
│   └── src/main/
│       ├── AndroidManifest.xml
│       └── java/com/khatasync/
│           ├── MainActivity.kt           # Jetpack Compose UI shell (Telemetry + 3-Way Shield)
│           ├── data/Models.kt            # Invoice, PO, Challan, Reconciliation & Telemetry models
│           ├── ocr/VernacularOcrEngine.kt# Bundled Latin + Devanagari offline OCR
│           ├── ai/LocalLlmEngine.kt      # LiteRT-LM Engine wrapper + fallback regex parser
│           ├── domain/ReconciliationEngine.kt # 3-Way Matcher & MSMED pay-by clock
│           ├── telemetry/DeviceTelemetryMonitor.kt # Thermal, battery, and inference latency HUD
│           └── bridge/OfficeKitExporter.kt # CSV/JSON export & local companion bridge client
├── gradle/libs.versions.toml             # Centralized Dec 2026 dependency versions
├── office-kit-companion/                 # Optional Green Light laptop companion dashboard
│   ├── sync_server.py
│   └── requirements.txt
├── sample-data/sample_bills.json         # Test PO / Challan / Invoice dataset
├── scripts/push_model.sh                 # ADB helper to push .litertlm model to device
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

---

## Quick Start

### 1. Open in Android Studio
Open the root `KhataSync/` directory in Android Studio (AGP 8.7+ / Kotlin 2.3.0+, JDK 17+).  
*Note: If your local toolchain uses Kotlin 2.2.x, change `litertlm` in `gradle/libs.versions.toml` from `0.18.1` to `0.16.1`.*

### 2. Push On-Device LLM Bundle (Optional for Initial Boot)
Download a `.litertlm` model (e.g., `gemma-4-e2b-it-int4.litertlm` or `qwen2.5-1.5b-instruct.litertlm` from Hugging Face `litert-community`) and push it to your connected Android device:
```bash
chmod +x scripts/push_model.sh
./scripts/push_model.sh ./models/gemma-4-e2b-it-int4.litertlm
```
*If no model file is found on device, `LocalLlmEngine` automatically falls back to deterministic regex extraction so OCR + 3-way reconciliation work immediately.*

### 3. Start the Office Kit Laptop Companion (Green Light Mode)
```bash
cd office-kit-companion
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
python sync_server.py
```
Over USB (works in Airplane Mode):
```bash
adb reverse tcp:8765 tcp:8765
```

---

## HackTracker Optimization Strategy
- **Sensor Gating:** Keep camera analysis throttled and wake LiteRT-LM only after OCR detects structured bill text.
- **Bundled Models Only:** Bundled ML Kit Devanagari/Latin OCR + local `.litertlm` weights guarantee zero network calls during Airplane Mode judging.
- **Thermal Visibility:** Live `PowerManager` thermal state + battery temperature + inference latency telemetry built into the app HUD.

"""
KhataSync Office Kit Companion Server (Green Light Laptop Bridge)
Receives reconciled invoice batches over USB (`adb reverse tcp:8765 tcp:8765`) or LAN
and exports Tally/TReDS-ready CSV files locally.
"""
import csv
import json
from datetime import datetime
from pathlib import Path
from flask import Flask, jsonify, request

app = Flask(__name__)
EXPORT_DIR = Path("exports")
EXPORT_DIR.mkdir(exist_ok=True)
LATEST_BATCH = []


@app.route("/", methods=["GET"])
def index():
    return jsonify({
        "service": "KhataSync Office Kit Companion",
        "records_synced": len(LATEST_BATCH),
        "latest_batch": LATEST_BATCH,
    })


@app.route("/sync", methods=["POST"])
def sync_batch():
    global LATEST_BATCH
    payload = request.get_json(force=True)
    if not isinstance(payload, list):
        return jsonify({"error": "Expected JSON array of ReconciliationResult"}), 400

    LATEST_BATCH = payload
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    json_path = EXPORT_DIR / f"khatasync_{stamp}.json"
    csv_path = EXPORT_DIR / f"khatasync_{stamp}.csv"

    json_path.write_text(json.dumps(payload, indent=2), encoding="utf-8")

    with csv_path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        writer.writerow([
            "Reference", "Vendor", "Severity", "InvoiceTotalINR",
            "DaysElapsed", "DaysRemainingMSMED", "StatutoryInterestINR"
        ])
        for r in payload:
            writer.writerow([
                r.get("referenceKey"),
                r.get("vendorName"),
                r.get("severity"),
                r.get("invoiceTotalInr"),
                r.get("daysElapsed"),
                r.get("daysRemainingMsmed"),
                r.get("estimatedStatutoryInterestInr"),
            ])

    return jsonify({
        "status": "ok",
        "saved_json": str(json_path),
        "saved_csv": str(csv_path),
        "count": len(payload),
    })


if __name__ == "__main__":
    print("KhataSync Companion listening on http://127.0.0.1:8765 ...")
    app.run(host="0.0.0.0", port=8765, debug=False)

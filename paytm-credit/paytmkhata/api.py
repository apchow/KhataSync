"""FastAPI service and demo screen.

Run:  uvicorn paytmkhata.api:app --port 8000   then open http://localhost:8000
"""

from __future__ import annotations

import base64
import binascii
from datetime import date, timedelta
from pathlib import Path
from typing import Optional

from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

from . import bills, clock, explain, models, offer, samples
from .clock import Category, Direction, Document, Party, Purchase
from .data import TODAY

STATIC = Path(__file__).resolve().parent.parent / "static"
app = FastAPI(title="KhataSync for Paytm", version="0.1.0")
app.mount("/static", StaticFiles(directory=STATIC), name="static")

_bundle: Optional[models.Bundle] = None
DEMO_MERCHANTS = 12


def bundle() -> models.Bundle:
    global _bundle
    if _bundle is None:
        _bundle = models.load()
    return _bundle


def _series(merchant_id: str):
    b = bundle()
    m = next((m for m in b.merchants if m.merchant_id == merchant_id), None)
    if m is None:
        raise HTTPException(404, "Unknown merchant")
    s = b.history[b.history["merchant_id"] == merchant_id].set_index("date")["settlement"]
    return m, s


@app.get("/")
def index():
    return FileResponse(STATIC / "index.html")


@app.get("/api/meta")
def meta():
    b = bundle()
    merchants = []
    for m in b.merchants[:DEMO_MERCHANTS]:
        _, s = _series(m.merchant_id)
        merchants.append({"id": m.merchant_id, "name": m.name, "category": m.category,
                          "city": m.city, "avg_daily": round(float(s.tail(28).mean()))})
    sc = samples.scenarios()
    return {
        "today": TODAY.isoformat(),
        "merchants": merchants,
        "scenarios": [{"id": k, "title": v["title"], "story": v["story"],
                       "has_objection": "objection" in v} for k, v in sc.items()],
        "text_bills": samples.TEXT_BILLS,
        "metrics": models._round(b.metrics),
        "claude_available": bills.claude_available(),
        "languages": list(explain.LANGS),
    }


class AnalyzeRequest(BaseModel):
    merchant_id: str
    scenario_id: Optional[str] = None
    purchase: Optional[Purchase] = None
    raise_objection: bool = False
    lang: str = "en"


def _purchase_for(req: AnalyzeRequest) -> Purchase:
    if req.purchase is not None:
        return req.purchase
    sc = samples.scenarios().get(req.scenario_id or "")
    if sc is None:
        raise HTTPException(404, "Unknown scenario")
    p = sc["purchase"].model_copy(deep=True)
    if req.raise_objection and "objection" in sc:
        p.objection_raised = sc["objection"]["raised"]
        p.objection_resolved = sc["objection"]["resolved"]
    return p


@app.post("/api/analyze")
def analyze(req: AnalyzeRequest):
    m, s = _series(req.merchant_id)
    p = _purchase_for(req)
    a = clock.analyse(p, TODAY)
    out = {
        "purchase": p.model_dump(mode="json"),
        "analysis": a.model_dump(mode="json"),
        "objection_draft": (clock.draft_objection(p, a, p.objection_raised or TODAY)
                            if a.discrepancies else None),
        "reminder": clock.draft_reminder(p, a, "hi" if req.lang == "hi" else "en",
                                         payment_link="paytm.me/your-shop" if p.direction == Direction.SALE else None),
        "history": [{"date": d.isoformat(), "value": round(float(v))}
                    for d, v in s[s.index >= TODAY - timedelta(days=42)].items()],
        "decision": None,
    }
    if p.direction == Direction.PURCHASE and a.clock.pay_by and p.paid_on is None:
        b = bundle()
        try:
            d = offer.decide(a.payable, a.clock.pay_by, p.supplier.name, a.clock.statute_applies,
                             s, m.category, b.forecaster, b.risk, TODAY)
        except ValueError as e:
            out["decision_error"] = str(e)
        else:
            fc = d.pop("forecast")
            out["decision"] = {
                "kind": d["kind"], "pay_on": d["pay_on"].isoformat(),
                "own_p10": round(d["own_p10"]), "own_p50": round(d["own_p50"]),
                "options": d["options"], "chosen": d.get("chosen"),
                "explanation": explain.explain(d, req.lang),
                "forecast": [{"date": r.date.isoformat(), "p10": round(r.p10), "p50": round(r.p50),
                              "p90": round(r.p90)} for r in fc.itertuples()],
            }
    return out


def purchase_from_fields(f: bills.BillFields) -> Purchase:
    """A pasted or photographed invoice on its own: delivery is taken as the invoice date."""
    if f.total_amount is None:
        raise HTTPException(422, "Couldn't find the bill's total.")
    issued = f.invoice_date or TODAY
    terms = f.payment_terms_days
    if terms is None and f.due_date and f.invoice_date:
        terms = (f.due_date - f.invoice_date).days
    supplier = Party(name=f.supplier_name or "Supplier", gstin=f.supplier_gstin,
                     category=Category.MICRO if f.supplier_is_msme else Category.UNKNOWN)
    return Purchase(supplier=supplier, written_credit_days=terms,
                    invoice=Document(number=f.invoice_number or "-", issue_date=issued,
                                     items=[], declared_total=f.total_amount))


def _read_response(f: bills.BillFields) -> dict:
    return {"fields": f.model_dump(mode="json"), "gstin_valid": bills.gstin_valid(f.supplier_gstin),
            "purchase": purchase_from_fields(f).model_dump(mode="json"),
            "assumptions": ["Delivery date taken as the invoice date.",
                            "A Udyam mention is taken as a micro enterprise until the certificate is scanned."
                            if f.supplier_is_msme else
                            "No Udyam number on the bill, so the MSMED clock isn't applied."]}


class TextIn(BaseModel):
    text: str


@app.post("/api/read-text")
def read_text(body: TextIn):
    return _read_response(bills.extract_from_text(body.text))


class ImageIn(BaseModel):
    image_b64: str
    media_type: str = "image/jpeg"


@app.post("/api/read-image")
def read_image(body: ImageIn):
    if not bills.claude_available():
        raise HTTPException(400, "Photo reading needs ANTHROPIC_API_KEY on the server. Paste the bill text instead.")
    if body.media_type not in ("image/jpeg", "image/png", "image/webp", "image/gif"):
        raise HTTPException(415, "Use a JPEG, PNG, WebP or GIF photo.")
    try:
        raw = base64.b64decode(body.image_b64, validate=True)
    except binascii.Error:
        raise HTTPException(400, "The image isn't valid base64.")
    try:
        return _read_response(bills.extract_from_image(raw, body.media_type))
    except ValueError as e:
        raise HTTPException(422, str(e))

"""Read a supplier bill: GSTIN, invoice number, dates and total.

Two readers:
- `extract_from_text`: rules over the bill's text (works offline; used by the
  sample bills and the paste box).
- `extract_from_image`: Claude vision with structured output. Optional; runs
  only when ANTHROPIC_API_KEY is set, because every call is billed.

Either way the GSTIN checksum is verified locally before anything else trusts it.
"""

from __future__ import annotations

import base64
import os
import re
from datetime import date, datetime
from typing import Optional

from pydantic import BaseModel, Field

GSTIN_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
GSTIN_RE = re.compile(r"\b\d{2}[A-Z]{5}\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]\b")


class BillFields(BaseModel):
    supplier_name: Optional[str] = Field(None, description="Seller's business name")
    supplier_gstin: Optional[str] = Field(None, description="Seller's 15-character GSTIN")
    invoice_number: Optional[str] = None
    invoice_date: Optional[date] = None
    due_date: Optional[date] = Field(None, description="Payment due date, if printed")
    total_amount: Optional[float] = Field(None, description="Grand total payable, in rupees")
    supplier_is_msme: Optional[bool] = Field(None, description="True if the bill shows a Udyam/MSME registration")
    payment_terms_days: Optional[int] = Field(None, description="Credit period in days, if printed")


def gstin_check_char(first14: str) -> str:
    total = 0
    for i, ch in enumerate(first14):
        product = GSTIN_CHARS.index(ch) * (1 if i % 2 == 0 else 2)
        total += product // 36 + product % 36
    return GSTIN_CHARS[(36 - total % 36) % 36]


def gstin_valid(gstin: Optional[str]) -> bool:
    if not gstin or not GSTIN_RE.fullmatch(gstin):
        return False
    return gstin_check_char(gstin[:14]) == gstin[14]


def make_gstin(state: str, pan: str, entity: str = "1") -> str:
    """Build a checksum-valid GSTIN (used for synthetic sample bills)."""
    first14 = f"{state}{pan}{entity}Z"
    return first14 + gstin_check_char(first14)


_DATE_FORMATS = ("%d/%m/%Y", "%d-%m-%Y", "%d.%m.%Y", "%Y-%m-%d", "%d %b %Y", "%d %B %Y")


def _parse_date(s: str) -> Optional[date]:
    s = s.strip().rstrip(".,")
    for fmt in _DATE_FORMATS:
        try:
            return datetime.strptime(s, fmt).date()
        except ValueError:
            continue
    return None


def _find(pattern: str, text: str) -> Optional[str]:
    m = re.search(pattern, text, re.IGNORECASE | re.MULTILINE)
    return m.group(1).strip() if m else None


_DATE = r"(\d{1,2}[/.\-]\d{1,2}[/.\-]\d{4}|\d{4}-\d{2}-\d{2}|\d{1,2} [A-Za-z]{3,9} \d{4})"


def extract_from_text(text: str) -> BillFields:
    gstins = GSTIN_RE.findall(text.upper())
    amount = _find(r"(?:grand\s+total|total\s+payable|amount\s+payable|net\s+amount)\s*[:\-]?\s*(?:rs\.?|inr|₹)?\s*([\d,]+(?:\.\d{1,2})?)", text)
    terms = _find(r"(?:payment\s+terms|credit\s+period)\s*[:\-]?\s*(\d{1,3})\s*days", text)
    lines = [ln.strip() for ln in text.strip().splitlines() if ln.strip()]
    return BillFields(
        supplier_name=lines[0] if lines else None,
        supplier_gstin=gstins[0] if gstins else None,  # the seller's GSTIN is printed first
        invoice_number=_find(r"invoice\s*(?:no\.?|number|#)\s*[:\-]?\s*([A-Z0-9/\-]+)", text),
        invoice_date=_parse_date(_find(r"invoice\s+date\s*[:\-]?\s*" + _DATE, text) or ""),
        due_date=_parse_date(_find(r"due\s+(?:date|on)\s*[:\-]?\s*" + _DATE, text) or ""),
        total_amount=float(amount.replace(",", "")) if amount else None,
        supplier_is_msme=bool(re.search(r"udyam|msme", text, re.IGNORECASE)),
        payment_terms_days=int(terms) if terms else None,
    )


CLAUDE_MODEL = "claude-opus-5-5"
_PROMPT = (
    "This is a supplier's tax invoice sent to a small Indian shop. Read the fields "
    "printed on it. Leave a field empty when it is not printed; do not guess."
)


def claude_available() -> bool:
    return bool(os.environ.get("ANTHROPIC_API_KEY"))


def extract_from_image(image_bytes: bytes, media_type: str) -> BillFields:
    """Read a bill photo with Claude. Each call is billed to the key's owner."""
    import anthropic  # optional dependency

    client = anthropic.Anthropic()
    response = client.beta.messages.parse(
        model=CLAUDE_MODEL,
        max_tokens=2048,
        betas=["server-side-fallback-2026-07-01"],
        fallbacks="default",
        output_format=BillFields,
        messages=[{
            "role": "user",
            "content": [
                {"type": "image", "source": {"type": "base64", "media_type": media_type,
                                             "data": base64.standard_b64encode(image_bytes).decode()}},
                {"type": "text", "text": _PROMPT},
            ],
        }],
    )
    if response.stop_reason == "refusal":
        raise ValueError("The model declined to read this image.")
    parsed = response.parsed_output
    if parsed is None:
        raise ValueError("Could not read the bill.")
    return parsed

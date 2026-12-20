"""Demo scenarios, dated relative to the demo day. Names, GSTINs and Udyam numbers are made up."""

from __future__ import annotations

from datetime import timedelta

from .bills import make_gstin
from .clock import Activity, Category, Direction, Document, LineItem, Party, Purchase
from .data import TODAY


def _day(n: int):
    return TODAY + timedelta(days=n)


BOXES = "Corrugated Boxes 12x12"


def scenarios() -> dict[str, dict]:
    balaji = Party(name="Shree Balaji Packaging", gstin=make_gstin("29", "ABCDE1234F"),
                   udyam_number="UDYAM-KR-03-0012345", category=Category.MICRO,
                   activity=Activity.MANUFACTURING)
    return {
        "boxes": {
            "title": "Packaging supplier: short delivery and a rate rise",
            "story": "KhataSync's own sample, scaled up: 1,000 boxes ordered at ₹42, 950 arrived (50 damaged, noted in Hindi on the challan), invoiced 1,000 at ₹45.",
            "purchase": Purchase(
                supplier=balaji,
                po=Document(number="PO-2026-104", issue_date=_day(-14), declared_total=49_560,
                            items=[LineItem(name=BOXES, quantity=1000, unit_price=42)]),
                challan=Document(number="CH-882", issue_date=_day(-12), declared_total=47_082,
                                 note="माल प्राप्त: 950 डिब्बे (50 क्षतिग्रस्त)",
                                 items=[LineItem(name=BOXES, quantity=950, unit_price=42)]),
                invoice=Document(number="INV-2026-991", issue_date=_day(-10), declared_total=53_100,
                                 items=[LineItem(name=BOXES, quantity=1000, unit_price=45)]),
            ),
            "objection": {"raised": _day(-9), "resolved": _day(-3)},
        },
        "distributor": {
            "title": "FMCG distributor (trader): agreed 12-day terms",
            "story": "Oil and dal from a distributor. Traders aren't covered by the MSMED clock, so the agreed 12 days apply.",
            "purchase": Purchase(
                supplier=Party(name="Sri Venkateshwara Distributors", gstin=make_gstin("29", "AAKFS4821K"),
                               category=Category.MICRO, activity=Activity.TRADING_ONLY),
                written_credit_days=12,
                challan=Document(number="SVD-DC-118", issue_date=_day(-9), declared_total=31_920,
                                 items=[LineItem(name="Sunflower oil 1L x12", quantity=20, unit_price=1_520, gst_percent=5)]),
                invoice=Document(number="SVD/2026/4471", issue_date=_day(-9), declared_total=31_920,
                                 items=[LineItem(name="Sunflower oil 1L x12", quantity=20, unit_price=1_520, gst_percent=5)]),
            ),
        },
        "sale": {
            "title": "Your own invoice to a bigger buyer, 20 days late",
            "story": "The shop is the supplier here. The buyer is past the legal date, so KhataSync drafts the reminder.",
            "purchase": Purchase(
                supplier=Party(name="Your shop", category=Category.MICRO, activity=Activity.MANUFACTURING,
                               udyam_number="UDYAM-KR-03-0099999"),
                direction=Direction.SALE, counterparty="Metro Retail Pvt Ltd",
                challan=Document(number="DC-311", issue_date=_day(-35), declared_total=28_320,
                                 items=[LineItem(name="Printed cartons", quantity=400, unit_price=60)]),
                invoice=Document(number="INV-311", issue_date=_day(-35), declared_total=28_320,
                                 items=[LineItem(name="Printed cartons", quantity=400, unit_price=60)]),
            ),
        },
    }


def _d(n: int) -> str:
    return _day(n).strftime("%d/%m/%Y")


TEXT_BILLS = [
    {"id": "pharma", "title": "Pharma stockist bill, ₹62,300",
     "text": f"""Arogya Pharma Distributors LLP
Plot 7, KIADB Industrial Area, Hubballi 580030
GSTIN: {make_gstin('29', 'ABDFA3390C')}
TAX INVOICE
Invoice No: APD-88213
Invoice Date: {_d(-24)}
Due date: {_d(6)}
Paracetamol 650 strips, antibiotics, ORS (see annexure)
Taxable value                               59,333.33
IGST 5%                                      2,966.67
Grand Total: Rs. 62,300.00
"""},
    {"id": "packaging", "title": "Small packaging bill, ₹4,250",
     "text": f"""Ganesh Packaging Works
Industrial Estate, Rajajinagar, Bengaluru 560010
GSTIN: {make_gstin('29', 'AFGPG5523D')}
MSME (Udyam) registered
TAX INVOICE
Invoice No: GPW/1187
Invoice Date: {_d(-2)}
Carry bags and boxes
Taxable value                                3,601.69
CGST 9% + SGST 9%                              648.31
Grand Total: Rs. 4,250.00
"""},
]

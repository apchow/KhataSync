"""KhataSync's core, ported from Kotlin: three-way match, the MSMED payment clock,
the written objection and the reminder.

Same rules as `DueDateCalculator.kt` and `ReconciliationEngine.kt` in the Android
app, so the phone and the credit service give the same dates. The rule values
live in `rules.json`, so a change in the law or the bank rate is a data update.
"""

from __future__ import annotations

import json
from datetime import date, timedelta
from enum import Enum
from pathlib import Path
from typing import Optional

from pydantic import BaseModel

RULES = json.loads((Path(__file__).with_name("rules.json")).read_text())["msmed"]


class Direction(str, Enum):
    PURCHASE = "PURCHASE"  # the shop is the buyer and owes the supplier
    SALE = "SALE"          # the shop is the supplier and is owed


class Category(str, Enum):
    MICRO = "MICRO"
    SMALL = "SMALL"
    MEDIUM = "MEDIUM"
    UNKNOWN = "UNKNOWN"


class Activity(str, Enum):
    MANUFACTURING = "MANUFACTURING"
    SERVICES = "SERVICES"
    TRADING_ONLY = "TRADING_ONLY"
    UNKNOWN = "UNKNOWN"


class Party(BaseModel):
    name: str
    gstin: Optional[str] = None
    udyam_number: Optional[str] = None
    category: Category = Category.UNKNOWN
    activity: Activity = Activity.UNKNOWN

    @property
    def statute_applies(self) -> bool:
        """Sections 15 and 16 (and so 43B(h)) cover micro and small suppliers that aren't trading-only."""
        return self.category in (Category.MICRO, Category.SMALL) and self.activity != Activity.TRADING_ONLY


class LineItem(BaseModel):
    name: str
    quantity: float
    unit_price: float
    gst_percent: float = 18.0

    @property
    def line_total(self) -> float:
        return self.quantity * self.unit_price * (1 + self.gst_percent / 100)


class Document(BaseModel):
    number: str
    issue_date: date
    items: list[LineItem]
    declared_total: float
    note: Optional[str] = None


class Purchase(BaseModel):
    """One purchase as KhataSync sees it: the order, the challan and the invoice."""
    supplier: Party
    direction: Direction = Direction.PURCHASE
    counterparty: Optional[str] = None  # the buyer, on a SALE
    po: Optional[Document] = None
    challan: Optional[Document] = None
    invoice: Document
    written_credit_days: Optional[int] = None  # None means no written agreement
    objection_raised: Optional[date] = None
    objection_resolved: Optional[date] = None
    paid_on: Optional[date] = None


class Discrepancy(BaseModel):
    field: str
    expected: str
    actual: str
    impact: float


class Clock(BaseModel):
    statute_applies: bool
    delivery: date
    acceptance: Optional[date]  # None while a timely objection is open: the clock is paused
    pay_by: Optional[date]
    appointed_day: Optional[date]  # interest runs from here
    period_days: int
    basis: str

    @property
    def paused(self) -> bool:
        return self.acceptance is None


def compute_clock(delivery: date, written_credit_days: Optional[int] = None,
                  objection_raised: Optional[date] = None,
                  objection_resolved: Optional[date] = None,
                  statute_applies: bool = True) -> Clock:
    no_agr, cap, window = RULES["no_agreement_days"], RULES["max_agreed_days"], RULES["objection_window_days"]
    if not statute_applies:
        # Outside the MSMED Act only the agreed terms matter, and they aren't capped at 45 days.
        period = written_credit_days if written_credit_days is not None else no_agr
        basis = ("MSMED clock doesn't apply to this supplier; "
                 + (f"agreed terms of {period} days from delivery" if written_credit_days is not None
                    else f"no agreed terms found, so {period} days from delivery is assumed"))
        pay_by = delivery + timedelta(days=period)
        return Clock(statute_applies=False, delivery=delivery, acceptance=delivery, pay_by=pay_by,
                     appointed_day=None, period_days=period, basis=basis)
    if written_credit_days is None:
        period = no_agr
        terms = f"no written agreement: {no_agr} days from acceptance"
    else:
        period = max(0, min(written_credit_days, cap))
        terms = (f"written agreement of {written_credit_days} days, capped at {cap} days from acceptance"
                 if written_credit_days > cap else f"written agreement: {period} days from acceptance")

    timely = objection_raised is not None and (objection_raised - delivery).days <= window
    if not timely:
        acceptance = delivery
    elif objection_resolved is None:
        acceptance = None
    else:
        acceptance = max(objection_resolved, delivery)

    if acceptance is None:
        basis = f"{terms}; paused until the written objection is resolved"
    elif timely:
        basis = f"{terms}; accepted on objection removal"
    else:
        basis = f"{terms}; accepted on delivery"
    pay_by = acceptance + timedelta(days=period) if acceptance else None
    return Clock(statute_applies=statute_applies, delivery=delivery, acceptance=acceptance,
                 pay_by=pay_by, appointed_day=pay_by + timedelta(days=1) if pay_by else None,
                 period_days=period, basis=basis)


def statutory_interest(amount: float, pay_by: Optional[date], today: date) -> float:
    """Section 16: compound interest with monthly rests at 3x the RBI bank rate, from the appointed day."""
    if pay_by is None or today <= pay_by:
        return 0.0
    rate = RULES["interest_multiple_of_bank_rate"] * RULES["rbi_bank_rate"]
    months = (today - pay_by).days / 30.0
    return amount * ((1 + rate / 12) ** months - 1)


def three_way_match(po: Optional[Document], challan: Optional[Document],
                    invoice: Document) -> list[Discrepancy]:
    out: list[Discrepancy] = []
    key = lambda i: i.name.lower().strip()
    ch = {key(i): i for i in challan.items} if challan else {}
    order = {key(i): i for i in po.items} if po else {}
    for item in invoice.items:
        c, p = ch.get(key(item)), order.get(key(item))
        if c and abs(item.quantity - c.quantity) > 0.001:
            out.append(Discrepancy(field=f"Quantity ({item.name})",
                                   expected=f"{c.quantity:g} received (challan)",
                                   actual=f"{item.quantity:g} billed (invoice)",
                                   impact=(item.quantity - c.quantity) * item.unit_price))
        if p and abs(item.unit_price - p.unit_price) > 0.5:
            out.append(Discrepancy(field=f"Rate ({item.name})",
                                   expected=f"₹{p.unit_price:g} (order)",
                                   actual=f"₹{item.unit_price:g} (invoice)",
                                   impact=(item.unit_price - p.unit_price) * item.quantity))
    computed = sum(i.line_total for i in invoice.items)
    if invoice.items and abs(computed - invoice.declared_total) > 2.0:
        out.append(Discrepancy(field="Invoice total", expected=f"₹{computed:.2f}",
                               actual=f"₹{invoice.declared_total:.2f}",
                               impact=invoice.declared_total - computed))
    return out


def accepted_amount(po: Optional[Document], challan: Optional[Document], invoice: Document) -> float:
    """What the shop should pay: quantity received at the ordered rate, with GST."""
    if not challan:
        return invoice.declared_total
    order = {i.name.lower().strip(): i for i in po.items} if po else {}
    total = 0.0
    for c in challan.items:
        p = order.get(c.name.lower().strip())
        rate = min(c.unit_price, p.unit_price) if p else c.unit_price
        total += c.quantity * rate * (1 + c.gst_percent / 100)
    return round(total, 2)


def financial_year_end(d: date) -> date:
    """31 March that ends the Indian financial year containing d."""
    end = date(d.year, 3, 31)
    return end if d <= end else date(d.year + 1, 3, 31)


def sec_43bh_status(direction: Direction, statute_applies: bool, booked_on: date, pay_by: Optional[date],
                    paid_on: Optional[date], today: date) -> tuple[str, Optional[date]]:
    """Section 43B(h) for the buyer, same rules as Section43BhCalculator.kt.

    A late payment to a micro or small supplier is deducted only in the year it is paid, so the
    question is whether the bill will still be unpaid and late on 31 March. Returns (status, act_by):
    act_by is the last day to pay and keep the expense in the year of purchase.
    """
    if direction == Direction.SALE or not statute_applies or pay_by is None:
        return "NOT_APPLICABLE", None
    year_end = financial_year_end(booked_on)
    if paid_on is not None:
        if paid_on <= pay_by:
            return "PAID_ON_TIME", None
        return ("PAID_LATE_SAME_YEAR", None) if paid_on <= year_end else ("PAID_LATE_DEFERRED", None)
    if pay_by > year_end:
        return ("ON_TRACK", pay_by) if today <= pay_by else ("DEFERRED", None)
    if today <= pay_by:
        return "DUE_BEFORE_YEAR_END", year_end
    if today <= year_end:
        return "LATE_PAY_BEFORE_YEAR_END", year_end
    return "DEFERRED", None


class Analysis(BaseModel):
    discrepancies: list[Discrepancy]
    disputed_amount: float
    payable: float
    clock: Clock
    days_left: Optional[int]
    interest_so_far: float
    at_risk_43bh: bool
    sec_43bh: str = "NOT_APPLICABLE"  # see sec_43bh_status
    sec_43bh_act_by: Optional[date] = None


def analyse(p: Purchase, today: date) -> Analysis:
    disc = three_way_match(p.po, p.challan, p.invoice)
    delivery = p.challan.issue_date if p.challan else p.invoice.issue_date
    clock = compute_clock(delivery, p.written_credit_days, p.objection_raised,
                          p.objection_resolved, p.supplier.statute_applies)
    payable = accepted_amount(p.po, p.challan, p.invoice) if disc else p.invoice.declared_total
    days_left = (clock.pay_by - today).days if clock.pay_by else None
    unpaid = p.paid_on is None
    interest = statutory_interest(payable, clock.pay_by, today) if (clock.statute_applies and unpaid) else 0.0
    tax_status, act_by = sec_43bh_status(p.direction, clock.statute_applies, p.invoice.issue_date,
                                         clock.pay_by, p.paid_on, today)
    return Analysis(discrepancies=disc, disputed_amount=round(p.invoice.declared_total - payable, 2),
                    payable=payable, clock=clock, days_left=days_left,
                    interest_so_far=round(interest, 2),
                    at_risk_43bh=bool(clock.statute_applies and unpaid and days_left is not None and days_left < 0
                                      and p.direction == Direction.PURCHASE),
                    sec_43bh=tax_status, sec_43bh_act_by=act_by)


def _d(x: Optional[date]) -> str:
    return x.strftime("%d %b %Y") if x else "on hold"


def draft_objection(p: Purchase, a: Analysis, on: date) -> str:
    """A dated written objection from the mismatch list. The shop sends it; we only draft it."""
    lines = [f"To: {p.supplier.name}" + (f" (GSTIN {p.supplier.gstin})" if p.supplier.gstin else ""),
             f"Date: {_d(on)}",
             f"Subject: Objection to invoice {p.invoice.number} for goods delivered on {_d(a.clock.delivery)}",
             "",
             "We received the goods but can't accept this invoice as billed, for these reasons:"]
    for d in a.discrepancies:
        lines.append(f"- {d.field}: {d.expected}, but {d.actual} (₹{d.impact:,.2f})")
    lines += ["",
              f"Please send a credit note or a revised invoice for ₹{a.payable:,.2f}. "
              "We will pay within the agreed period once this is resolved.",
              "", "Regards"]
    return "\n".join(lines)


def draft_reminder(p: Purchase, a: Analysis, lang: str = "en", payment_link: Optional[str] = None,
                   add_43bh_line: bool = True) -> str:
    """SALE: the shop is owed, so the message goes to the buyer. PURCHASE: a note to the shop to pay."""
    amt = f"₹{a.payable:,.2f}"
    if p.direction == Direction.SALE:
        buyer = p.counterparty or "Sir/Madam"
        late = a.days_left is not None and a.days_left < 0
        if lang == "hi":
            msg = (f"नमस्ते {buyer}, इनवॉइस {p.invoice.number} ({amt}) MSMED कानून के तहत {_d(a.clock.pay_by)} तक देय था"
                   + (f" और {-a.days_left} दिन से बकाया है। अब तक का ब्याज: ₹{a.interest_so_far:,.2f}।" if late else "।"))
            if late and add_43bh_line:
                msg += " ध्यान दें: MSME को देर से किया गया भुगतान, भुगतान होने तक आपके खर्च में नहीं गिना जाता (धारा 43B(h))।"
            msg += " कृपया जल्द भुगतान करें।"
        else:
            msg = (f"Namaste {buyer}, invoice {p.invoice.number} ({amt}) was due on {_d(a.clock.pay_by)} under the MSMED Act"
                   + (f" and is {-a.days_left} days overdue. Statutory interest so far: ₹{a.interest_so_far:,.2f}." if late else "."))
            if late and add_43bh_line:
                msg += (" Please note that a late payment to an MSME can't be claimed as an expense until it is paid "
                        "(Section 43B(h)).")
            msg += " Kindly clear it at the earliest."
        if p.supplier.udyam_number:
            msg += f" Udyam: {p.supplier.udyam_number}."
        if payment_link:
            msg += f" Pay by UPI: {payment_link}"
        return msg
    if a.clock.paused:
        return f"Invoice {p.invoice.number} from {p.supplier.name} is on hold until your objection is resolved."
    if a.days_left is not None and a.days_left < 0:
        return (f"Overdue: you owe {p.supplier.name} {amt} for {p.invoice.number}. The pay-by date was "
                f"{_d(a.clock.pay_by)}, {-a.days_left} days ago. Estimated interest you may owe: ₹{a.interest_so_far:,.2f}.")
    return (f"Pay {p.supplier.name} {amt} for {p.invoice.number} by {_d(a.clock.pay_by)} "
            f"({a.days_left} days left; {a.clock.basis}).")

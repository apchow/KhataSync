"""Turn a bill and a forecast into a decision: pay it yourself, a credit offer, or a smaller one.

Pricing here is illustrative. In the real product the partner NBFC sets the
rate, underwrites and books the loan, and shows a Key Fact Statement; the payments app that
shows the offer acts as the lending service provider.
"""

from __future__ import annotations

import math
from datetime import date

import pandas as pd

from .data import TODAY
from .features import merchant_stats
from .forecast import SettlementForecaster
from .risk import (ASSUMED_FREE_CASH_SHARE, GRACE_DAYS, TENURES, RepaymentModel,
                   offer_features)

APPROVE_AT = 0.95          # minimum predicted chance of on-time repayment
DAILY_FEE_RATE = 0.0005    # illustrative: 0.05% of the credit per day (about 18% a year)
MIN_CREDIT = 1000
MAX_DAYS_AHEAD = 30


def _fmt(d: date) -> str:
    return d.strftime("%d %b %Y")


def decide(amount: float, pay_by: date, supplier: str, statute_applies: bool,
           series: pd.Series, category: str,
           forecaster: SettlementForecaster, risk: RepaymentModel,
           today: date = TODAY) -> dict:
    """Decide how a bill of `amount` due on `pay_by` gets paid on time."""
    if not amount or amount <= 0:
        raise ValueError("The bill has no amount to pay.")
    pay_on = max(pay_by, today)
    days = (pay_on - today).days
    if days > MAX_DAYS_AHEAD:
        raise ValueError("This bill is due more than 30 days from now; check back closer to the date.")
    due, msme_by = pay_by, (pay_by if statute_applies else None)

    horizon = days + max(TENURES) + GRACE_DAYS
    fc = forecaster.predict(series, category, today, horizon)
    stats = merchant_stats(series, today)
    bill_amt = float(amount)
    own_p10 = ASSUMED_FREE_CASH_SHARE * fc["p10"].iloc[:days].sum()
    own_p50 = ASSUMED_FREE_CASH_SHARE * fc["p50"].iloc[:days].sum()

    values = {"supplier": supplier, "bill": bill_amt, "due": _fmt(due), "pay_on": _fmt(pay_on),
              "msme_by": _fmt(msme_by) if msme_by else None}
    base = {"forecast": fc, "amount": bill_amt, "pay_on": pay_on, "due": due, "msme_by": msme_by,
            "own_p10": own_p10, "own_p50": own_p50}

    if own_p10 >= bill_amt:
        return {**base, "kind": "ok", "values": values, "options": []}

    own = math.floor(max(own_p10, 0) / 100) * 100
    credit = math.ceil((bill_amt - own) / 100) * 100
    own = round(bill_amt - credit)  # what the shop pays from its own takings
    loan_fc = fc.iloc[days:].reset_index(drop=True)

    def price(amount: float, tenure: int) -> dict:
        f = offer_features(loan_fc, stats, category, amount, tenure)
        p = float(risk.p_on_time(f)[0])
        fee = round(amount * DAILY_FEE_RATE * tenure)
        total = amount + fee
        inst = math.ceil(total / tenure)
        afford = inst <= ASSUMED_FREE_CASH_SHARE * loan_fc["p50"].iloc[:tenure].mean()
        return {"tenure": tenure, "credit": amount, "fee": fee, "total": total,
                "installment": inst, "p_on_time": p, "affordable": bool(afford),
                "apr": round(fee / amount * 365 / tenure * 100, 1)}

    options = [price(credit, t) for t in TENURES]
    chosen = next((o for o in options if o["p_on_time"] >= APPROVE_AT and o["affordable"]), None)
    if chosen:
        values.update(own=own, credit=credit, tenure=chosen["tenure"], inst=chosen["installment"],
                      total=chosen["total"], fee=chosen["fee"])
        return {**base, "kind": "offer", "values": values, "options": options, "chosen": chosen}

    # Largest credit that still clears the bar at the longest tenure.
    lo, hi = 0, int(credit)
    while hi - lo > 100:
        mid = (lo + hi) // 200 * 100
        o = price(mid, max(TENURES))
        if o["p_on_time"] >= APPROVE_AT and o["affordable"]:
            lo = mid
        else:
            hi = mid
    values.update(max_amount=lo, own=own, credit=credit)
    kind = "decline" if lo >= MIN_CREDIT else "decline_all"
    return {**base, "kind": kind, "values": values, "options": options}

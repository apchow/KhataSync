"""Synthetic merchant settlement data.

The real input would be each merchant's daily UPI QR settlements, used with consent.
For the prototype we generate a seeded, realistic-looking panel instead:
weekly rhythm by shop type, a salary-week bump at the start of each month,
festival peaks, slow trends, closed days and noise. Every number here is
synthetic and labelled as such in the UI.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date, timedelta

import numpy as np
import pandas as pd

TODAY = date(2026, 12, 16)
HISTORY_DAYS = 365
FUTURE_DAYS = 45  # hidden "what actually happened" window, used only to label training data

# Festival dates that lift retail sales (approximate, for the synthetic data only).
FESTIVALS = [
    date(2025, 12, 25), date(2026, 1, 14), date(2026, 3, 4), date(2026, 3, 20),
    date(2026, 8, 15), date(2026, 8, 28), date(2026, 9, 14), date(2026, 10, 20),
    date(2026, 11, 8), date(2026, 12, 25), date(2027, 1, 14),
]

# Weekly multipliers, Monday..Sunday, by shop type.
CATEGORIES = {
    "kirana": [0.95, 0.92, 0.95, 0.97, 1.05, 1.15, 1.10],
    "pharmacy": [1.08, 1.02, 1.00, 1.00, 1.00, 0.98, 0.92],
    "hardware": [1.05, 1.05, 1.05, 1.05, 1.05, 1.10, 0.55],
    "mobile_shop": [0.90, 0.88, 0.90, 0.95, 1.05, 1.20, 1.25],
    "restaurant": [0.85, 0.85, 0.90, 0.95, 1.10, 1.25, 1.30],
}

CITIES = ["Bengaluru", "Mysuru", "Hubballi", "Lucknow", "Indore", "Jaipur", "Patna", "Nagpur"]
SHOP_NAMES = {
    "kirana": ["Sri Lakshmi Stores", "Annapurna Kirana", "Balaji General Store", "Gupta Provision"],
    "pharmacy": ["Arogya Medicals", "Sai Pharma", "Jan Seva Chemist", "Apollo Medical Hall"],
    "hardware": ["Shree Hardware", "Ganesh Paints & Tools", "Patel Sanitary", "Vinayaka Electricals"],
    "mobile_shop": ["Mobile Zone", "Smart Recharge Point", "Kumar Mobiles", "Galaxy Phone Care"],
    "restaurant": ["Udupi Tiffins", "Sharma Bhojnalaya", "Chai Point Corner", "Biryani Mane"],
}


@dataclass
class Merchant:
    merchant_id: str
    name: str
    category: str
    city: str
    base_daily: float  # typical daily settlement in rupees
    volatility: float
    trend_per_year: float
    closed_rate: float
    free_cash_share: float  # share of settlements left after the shop's own costs
    shock: float  # multiplier applied in the hidden future window (1.0 = no shock)


def _make_merchants(n: int, rng: np.random.Generator) -> list[Merchant]:
    merchants = []
    cats = list(CATEGORIES)
    for i in range(n):
        cat = cats[i % len(cats)]
        trend = float(rng.normal(0.05, 0.25))
        vol = float(rng.uniform(0.10, 0.55))
        closed = float(rng.choice([0.0, 0.01, 0.03, 0.08], p=[0.4, 0.3, 0.2, 0.1]))
        # Shops that are already shaky are more likely to hit a shock later.
        p_shock = 0.04 + 0.25 * max(0.0, -trend) + 0.15 * max(0.0, vol - 0.35) + 0.8 * closed
        shock = float(rng.uniform(0.35, 0.7)) if rng.random() < p_shock else 1.0
        merchants.append(
            Merchant(
                merchant_id=f"M{1000 + i}",
                name=f"{SHOP_NAMES[cat][i // len(cats) % 4]} #{i}",
                category=cat,
                city=CITIES[i % len(CITIES)],
                base_daily=float(np.exp(rng.normal(np.log(14000), 0.7))),
                volatility=vol,
                trend_per_year=trend,
                closed_rate=closed,
                free_cash_share=float(rng.uniform(0.18, 0.32)),
                shock=shock,
            )
        )
    return merchants


def _series(m: Merchant, start: date, days: int, rng: np.random.Generator) -> pd.DataFrame:
    rows = []
    weekly = CATEGORIES[m.category]
    for k in range(days):
        d = start + timedelta(days=k)
        t_years = (d - TODAY).days / 365.0
        level = m.base_daily * (1 + m.trend_per_year * t_years)
        mult = weekly[d.weekday()]
        if d.day <= 7:
            mult *= 1.12  # salary week
        elif d.day >= 25:
            mult *= 0.93
        for f in FESTIVALS:
            gap = (f - d).days
            if 0 <= gap <= 4:
                mult *= 1.0 + 0.35 * (1 - gap / 5)
        if d > TODAY:
            mult *= m.shock
        noise = float(rng.lognormal(0, m.volatility * 0.6))
        amount = max(0.0, level * mult * noise)
        if rng.random() < m.closed_rate:
            amount = 0.0
        rows.append((m.merchant_id, d, round(amount, 2)))
    return pd.DataFrame(rows, columns=["merchant_id", "date", "settlement"])


def generate(n_merchants: int = 240, seed: int = 7):
    """Return (merchants, history, future).

    history: HISTORY_DAYS of settlements ending yesterday (what the payments app sees today).
    future: the next FUTURE_DAYS (what actually happens; used only to label training data).
    """
    rng = np.random.default_rng(seed)
    merchants = _make_merchants(n_merchants, rng)
    start = TODAY - timedelta(days=HISTORY_DAYS)
    frames = [_series(m, start, HISTORY_DAYS + FUTURE_DAYS, rng) for m in merchants]
    panel = pd.concat(frames, ignore_index=True)
    history = panel[panel["date"] < TODAY].reset_index(drop=True)
    future = panel[panel["date"] >= TODAY].reset_index(drop=True)
    return merchants, history, future


def is_festival_window(d: date) -> int:
    return int(any(0 <= (f - d).days <= 4 for f in FESTIVALS))

"""Probability that a bill-sized credit is repaid on time.

Repayment is a fixed daily debit (UPI AutoPay / e-NACH). A merchant can
only spend part of each day's settlements on it (the rest goes to stock,
rent and wages), and a shortfall rolls over. The loan is "on time" when
it is fully repaid within its tenure plus a 3-day grace.

Labels come from what actually happened after each historical anchor day,
so the model learns how far the forecast can be trusted for each kind of
shop. Features are the offer's size against the forecast free cash plus
the merchant's own history stats.
"""

from __future__ import annotations

from datetime import date, timedelta

import numpy as np
import pandas as pd
from sklearn.ensemble import HistGradientBoostingClassifier
from sklearn.metrics import brier_score_loss, roc_auc_score

from .data import TODAY
from .features import CAT_CODES, merchant_stats
from .forecast import SettlementForecaster, _rows

GRACE_DAYS = 3
ASSUMED_FREE_CASH_SHARE = 0.25  # what the lender assumes is spare for repayment
TENURES = (7, 14, 21, 30)
FEATURES = ["tenure", "load_p50", "load_p10", "inst_to_daily", "cat",
            "ratio7_28", "ratio28_90", "cv28", "zero28", "min7_28"]


def repaid_on_time(actual_settlements: np.ndarray, free_cash_share: float,
                   amount: float, tenure: int) -> bool:
    """Simulate daily debits against actual settlements.

    Cash set aside accumulates; each day the debit takes what is due so far.
    Fully repaid by tenure + grace days means on time.
    """
    window = actual_settlements[: tenure + GRACE_DAYS]
    return bool(free_cash_share * window.sum() >= amount)


def offer_features(fc: pd.DataFrame, stats: dict, category: str, amount: float,
                   tenure: int) -> dict:
    window = fc.iloc[: tenure + GRACE_DAYS]
    free_p50 = ASSUMED_FREE_CASH_SHARE * window["p50"].sum()
    free_p10 = ASSUMED_FREE_CASH_SHARE * window["p10"].sum()
    daily = ASSUMED_FREE_CASH_SHARE * max(stats["mean28"], 1.0)
    return {
        "tenure": tenure,
        "load_p50": amount / max(free_p50, 1.0),
        "load_p10": amount / max(free_p10, 1.0),
        "inst_to_daily": (amount / tenure) / daily,
        "cat": CAT_CODES[category],
        **{k: stats[k] for k in ("ratio7_28", "ratio28_90", "cv28", "zero28", "min7_28")},
    }


def build_offers(merchants, panel: pd.DataFrame, forecaster: SettlementForecaster,
                 anchors: list[date], rng: np.random.Generator,
                 per_anchor: int = 4) -> pd.DataFrame:
    """Sample synthetic offers at each anchor and label them from actual settlements."""
    by_m = {mid: g.set_index("date")["settlement"] for mid, g in panel.groupby("merchant_id")}
    feats = []
    for m in merchants:
        s = by_m[m.merchant_id]
        for a in anchors:
            hist = s[s.index < a]
            stats = merchant_stats(hist, a)
            fc = forecaster.predict_rows(_rows(hist, m.category, a, 30 + GRACE_DAYS))
            actual = s.reindex([a + timedelta(days=k) for k in range(30 + GRACE_DAYS)]).to_numpy()
            if np.isnan(actual).any():
                continue
            for _ in range(per_anchor):
                tenure = int(rng.choice(TENURES))
                # Bills from 1 to 12 days of typical takings.
                amount = float(stats["mean28"] * rng.uniform(1.0, 12.0) * ASSUMED_FREE_CASH_SHARE * tenure / 7)
                f = offer_features(fc, stats, m.category, amount, tenure)
                f["y"] = int(repaid_on_time(actual, m.free_cash_share, amount, tenure))
                f["merchant_id"] = m.merchant_id
                f["anchor"] = a
                feats.append(f)
    return pd.DataFrame(feats)


class RepaymentModel:
    def __init__(self, seed: int = 0):
        self.model = HistGradientBoostingClassifier(max_iter=300, learning_rate=0.05,
                                                    max_leaf_nodes=15, random_state=seed)

    def fit(self, offers: pd.DataFrame) -> "RepaymentModel":
        self.model.fit(offers[FEATURES], offers["y"])
        return self

    def p_on_time(self, rows: pd.DataFrame | dict) -> np.ndarray:
        if isinstance(rows, dict):
            rows = pd.DataFrame([rows])
        return self.model.predict_proba(rows[FEATURES])[:, 1]


def evaluate(model: RepaymentModel, offers: pd.DataFrame, approve_at: float = 0.95) -> dict:
    p = model.p_on_time(offers)
    y = offers["y"].to_numpy()
    approved = p >= approve_at
    return {
        "offers": int(len(y)),
        "base_on_time_rate": float(y.mean()),
        "auc": float(roc_auc_score(y, p)),
        "brier": float(brier_score_loss(y, p)),
        "approval_rate": float(approved.mean()),
        "on_time_rate_when_approved": float(y[approved].mean()) if approved.any() else float("nan"),
    }

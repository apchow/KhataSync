"""30-day settlement forecast with P10 / P50 / P90 bands.

One direct multi-horizon model per quantile (scikit-learn
HistGradientBoostingRegressor with quantile loss). Each row is
(merchant, anchor day, horizon h); the target is the settlement on
anchor + h divided by the merchant's 28-day mean, so one model serves
shops of every size. The baseline it must beat is seasonal-naive: the
mean of the same weekday over the last four weeks.
"""

from __future__ import annotations

from datetime import date, timedelta

import numpy as np
import pandas as pd
from sklearn.ensemble import HistGradientBoostingRegressor

from .data import TODAY, is_festival_window
from .features import CAT_CODES, merchant_stats, weekday_profile

HORIZON = 30
QUANTILES = (0.1, 0.5, 0.9)
FEATURES = [
    "h", "dow", "dom", "festival", "cat", "dow_ratio",
    "ratio7_28", "ratio28_90", "cv28", "zero28", "min7_28",
]


def _rows(series: pd.Series, category: str, anchor: date, horizon: int = HORIZON) -> pd.DataFrame:
    stats = merchant_stats(series, anchor)
    prof = weekday_profile(series, anchor)
    rows = []
    for h in range(horizon):
        d = anchor + timedelta(days=h)
        rows.append({
            "h": h, "dow": d.weekday(), "dom": d.day, "festival": is_festival_window(d),
            "cat": CAT_CODES[category], "dow_ratio": prof[d.weekday()],
            **{k: v for k, v in stats.items() if k != "mean28"},
            "date": d, "mean28": stats["mean28"],
        })
    return pd.DataFrame(rows)


def build_training(merchants, history: pd.DataFrame, anchors: list[date]) -> pd.DataFrame:
    by_m = {mid: g.set_index("date")["settlement"] for mid, g in history.groupby("merchant_id")}
    frames = []
    for m in merchants:
        s = by_m[m.merchant_id]
        for a in anchors:
            df = _rows(s, m.category, a)
            actual = s.reindex(df["date"]).to_numpy()
            df["y"] = actual / np.maximum(df["mean28"].to_numpy(), 1.0)
            df["actual"] = actual
            df["merchant_id"] = m.merchant_id
            df["anchor"] = a
            frames.append(df.dropna(subset=["y"]))
    return pd.concat(frames, ignore_index=True)


class SettlementForecaster:
    def __init__(self, seed: int = 0):
        self.models = {
            q: HistGradientBoostingRegressor(loss="quantile", quantile=q, max_iter=250,
                                             learning_rate=0.06, max_leaf_nodes=31,
                                             random_state=seed)
            for q in QUANTILES
        }

    def fit(self, train: pd.DataFrame) -> "SettlementForecaster":
        X = train[FEATURES]
        for q, model in self.models.items():
            model.fit(X, train["y"])
        return self

    def predict_rows(self, rows: pd.DataFrame) -> pd.DataFrame:
        out = rows[["date", "h"]].copy()
        scale = np.maximum(rows["mean28"].to_numpy(), 1.0)
        preds = {q: np.clip(self.models[q].predict(rows[FEATURES]), 0, None) * scale for q in QUANTILES}
        # Quantile models are fit separately; sort so P10 <= P50 <= P90 on every day.
        stacked = np.sort(np.vstack([preds[q] for q in QUANTILES]), axis=0)
        out["p10"], out["p50"], out["p90"] = stacked
        return out

    def predict(self, series: pd.Series, category: str, anchor: date = TODAY,
                horizon: int = HORIZON) -> pd.DataFrame:
        return self.predict_rows(_rows(series, category, anchor, horizon))


def seasonal_naive(series: pd.Series, anchor: date, horizon: int = HORIZON) -> np.ndarray:
    past = series[(series.index >= anchor - timedelta(days=28)) & (series.index < anchor)]
    by_dow = past.groupby([d.weekday() for d in past.index]).mean()
    return np.array([by_dow.get((anchor + timedelta(days=h)).weekday(), past.mean())
                     for h in range(horizon)])


def training_anchors(end: date, count: int = 16, step: int = 14) -> list[date]:
    """Anchors whose 30-day target window ends before `end`."""
    last = end - timedelta(days=HORIZON)
    return [last - timedelta(days=step * i) for i in range(count)]


def backtest(merchants, history: pd.DataFrame, seed: int = 0) -> dict:
    """Train on anchors before the last 30 days of history, test on the last 30."""
    test_anchor = TODAY - timedelta(days=HORIZON)
    train = build_training(merchants, history, training_anchors(test_anchor))
    model = SettlementForecaster(seed).fit(train)
    by_m = {mid: g.set_index("date")["settlement"] for mid, g in history.groupby("merchant_id")}

    abs_err_m = abs_err_n = total = covered = n = 0.0
    tot_err_m = tot_err_n = tot_actual = 0.0
    for m in merchants:
        s = by_m[m.merchant_id]
        hist = s[s.index < test_anchor]
        pred = model.predict(hist, m.category, test_anchor)
        actual = s.reindex(pred["date"]).to_numpy()
        naive = seasonal_naive(hist, test_anchor)
        abs_err_m += np.abs(pred["p50"].to_numpy() - actual).sum()
        abs_err_n += np.abs(naive - actual).sum()
        total += actual.sum()
        covered += ((actual >= pred["p10"]) & (actual <= pred["p90"])).sum()
        n += len(actual)
        tot_err_m += abs(pred["p50"].sum() - actual.sum())
        tot_err_n += abs(naive.sum() - actual.sum())
        tot_actual += actual.sum()
    return {
        "merchants": len(merchants),
        "daily_wape_model": abs_err_m / total,
        "daily_wape_naive": abs_err_n / total,
        "total30_wape_model": tot_err_m / tot_actual,
        "total30_wape_naive": tot_err_n / tot_actual,
        "p10_p90_coverage": covered / n,
    }

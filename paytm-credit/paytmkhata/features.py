"""Per-merchant history features shared by the forecast and risk models."""

from __future__ import annotations

from datetime import date, timedelta

import numpy as np
import pandas as pd

CAT_CODES = {"kirana": 0, "pharmacy": 1, "hardware": 2, "mobile_shop": 3, "restaurant": 4}


def merchant_stats(series: pd.Series, anchor: date) -> dict:
    """Stats from the 90 days before `anchor`. `series` is indexed by date."""
    s90 = series[(series.index >= anchor - timedelta(days=90)) & (series.index < anchor)]
    s28 = s90[s90.index >= anchor - timedelta(days=28)]
    s7 = s28[s28.index >= anchor - timedelta(days=7)]
    mean28 = float(s28.mean()) if len(s28) else 0.0
    mean90 = float(s90.mean()) if len(s90) else 0.0
    safe = max(mean28, 1.0)
    return {
        "mean28": mean28,
        "ratio7_28": float(s7.mean()) / safe if len(s7) else 1.0,
        "ratio28_90": mean28 / max(mean90, 1.0),
        "cv28": float(s28.std()) / safe if len(s28) > 1 else 0.0,
        "zero28": float((s28 == 0).mean()) if len(s28) else 0.0,
        "min7_28": float(s28.rolling(7).sum().min()) / (7 * safe) if len(s28) >= 7 else 1.0,
    }


def weekday_profile(series: pd.Series, anchor: date) -> np.ndarray:
    """Mean settlement by weekday over the last 8 weeks, as a ratio to the overall mean."""
    s = series[(series.index >= anchor - timedelta(days=56)) & (series.index < anchor)]
    if not len(s):
        return np.ones(7)
    by_dow = s.groupby([d.weekday() for d in s.index]).mean().reindex(range(7)).fillna(s.mean())
    return (by_dow / max(s.mean(), 1.0)).to_numpy()

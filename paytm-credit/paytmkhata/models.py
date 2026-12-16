"""Train (or load cached) models for the demo and report their test metrics."""

from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import timedelta
from pathlib import Path

import joblib
import numpy as np
import pandas as pd

from . import data
from .forecast import SettlementForecaster, backtest, build_training, training_anchors
from .risk import GRACE_DAYS, RepaymentModel, build_offers, evaluate

CACHE = Path(__file__).resolve().parent.parent / ".cache" / "models.joblib"


@dataclass
class Bundle:
    merchants: list
    history: pd.DataFrame
    forecaster: SettlementForecaster
    risk: RepaymentModel
    metrics: dict


def train(seed: int = 7) -> Bundle:
    merchants, history, future = data.generate(seed=seed)
    panel = pd.concat([history, future], ignore_index=True)

    forecast_metrics = backtest(merchants, history)
    forecaster = SettlementForecaster().fit(
        build_training(merchants, history, training_anchors(data.TODAY)))

    rng = np.random.default_rng(seed)
    window = 30 + GRACE_DAYS
    risk_anchors = [data.TODAY - timedelta(days=window + 14 * i) for i in range(12)]
    offers = build_offers(merchants, history, forecaster, risk_anchors, rng)
    risk = RepaymentModel().fit(offers)

    # Out-of-time test: offers made today, labelled by the hidden next 33 days,
    # which include business shocks the model never saw in training.
    test = build_offers(merchants, panel, forecaster, [data.TODAY], rng, per_anchor=8)
    metrics = {"forecast_backtest": forecast_metrics,
               "repayment_out_of_time": evaluate(risk, test),
               "repayment_train_offers": int(len(offers))}
    return Bundle(merchants, history, forecaster, risk, metrics)


def load(retrain: bool = False) -> Bundle:
    if CACHE.exists() and not retrain:
        return joblib.load(CACHE)
    bundle = train()
    CACHE.parent.mkdir(parents=True, exist_ok=True)
    joblib.dump(bundle, CACHE)
    return bundle


def _round(obj):
    if isinstance(obj, dict):
        return {k: _round(v) for k, v in obj.items()}
    if isinstance(obj, (float, np.floating)):
        return round(float(obj), 4)
    return obj


"""End to end through the API. Trains the models on first run (about a minute) and caches them."""
import pytest
from fastapi.testclient import TestClient

from khatacredit.api import app

client = TestClient(app)


@pytest.fixture(scope="module")
def meta():
    r = client.get("/api/meta")
    assert r.status_code == 200
    return r.json()


def test_meta(meta):
    assert len(meta["merchants"]) == 12
    m = meta["metrics"]
    assert m["forecast_backtest"]["daily_wape_model"] < m["forecast_backtest"]["daily_wape_naive"]
    assert m["repayment_out_of_time"]["auc"] > 0.8


def test_home_page():
    r = client.get("/")
    assert r.status_code == 200 and "KhataSync" in r.text


@pytest.mark.parametrize("scenario", ["boxes", "distributor", "sale"])
@pytest.mark.parametrize("lang", ["en", "hi", "kn"])
def test_every_scenario(meta, scenario, lang):
    for m in meta["merchants"][:4]:
        r = client.post("/api/analyze", json={"merchant_id": m["id"], "scenario_id": scenario, "lang": lang})
        assert r.status_code == 200, r.text
        j = r.json()
        assert j["reminder"]
        if scenario == "sale":
            assert j["decision"] is None and j["analysis"]["days_left"] < 0
        else:
            d = j["decision"]
            assert d["kind"] in ("ok", "offer", "decline", "decline_all")
            assert len(d["forecast"]) >= 1 and d["explanation"]
            if d["kind"] == "offer":
                c = d["chosen"]
                assert c["p_on_time"] >= 0.95 and c["affordable"]


def test_objection_pushes_pay_by_later(meta):
    mid = meta["merchants"][0]["id"]
    a = client.post("/api/analyze", json={"merchant_id": mid, "scenario_id": "boxes"}).json()
    b = client.post("/api/analyze", json={"merchant_id": mid, "scenario_id": "boxes", "raise_objection": True}).json()
    assert b["analysis"]["clock"]["pay_by"] > a["analysis"]["clock"]["pay_by"]
    assert b["objection_draft"]


def test_distributor_is_outside_msmed(meta):
    j = client.post("/api/analyze", json={"merchant_id": meta["merchants"][0]["id"],
                                          "scenario_id": "distributor"}).json()
    assert j["analysis"]["clock"]["statute_applies"] is False


def test_read_text_then_analyze(meta):
    text = meta["text_bills"][0]["text"]
    r = client.post("/api/read-text", json={"text": text}).json()
    assert r["gstin_valid"]
    j = client.post("/api/analyze", json={"merchant_id": meta["merchants"][1]["id"], "purchase": r["purchase"]})
    assert j.status_code == 200


def test_unknown_inputs():
    assert client.post("/api/analyze", json={"merchant_id": "nope", "scenario_id": "boxes"}).status_code == 404
    assert client.post("/api/analyze", json={"merchant_id": "M1000", "scenario_id": "nope"}).status_code == 404

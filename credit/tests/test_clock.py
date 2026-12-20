"""The KhataSync rules, checked against the original sample in sample_bills.json."""
import json
from datetime import date
from pathlib import Path

from khatacredit import clock
from khatacredit.clock import Category, Document, LineItem, Party, Purchase

SAMPLE = Path(__file__).resolve().parents[2] / "KhataSync-starter/KhataSync/sample-data/sample_bills.json"


def _doc(d):
    return Document(number=d["documentNumber"], issue_date=date.fromisoformat(d["issueDateIso"]),
                    items=[LineItem(name=i["skuOrName"], quantity=i["quantity"], unit_price=i["unitPriceInr"],
                                    gst_percent=i["gstPercent"]) for i in d["items"]],
                    declared_total=d["declaredTotalInr"])


def original():
    s = json.loads(SAMPLE.read_text())
    return Purchase(supplier=Party(name="Shree Balaji Packaging", category=Category.MICRO),
                    po=_doc(s["purchase_order"]), challan=_doc(s["delivery_challan"]),
                    invoice=_doc(s["gst_invoice"]))


def test_golden_pay_by_matches_khatasync():
    a = clock.analyse(original(), date(2026, 11, 1))
    assert a.clock.pay_by == date(2026, 11, 6)
    assert a.clock.appointed_day == date(2026, 11, 7)
    assert a.days_left == 5


def test_three_way_match_impacts():
    a = clock.analyse(original(), date(2026, 11, 1))
    impacts = sorted(round(d.impact) for d in a.discrepancies)
    assert impacts == [225, 300]
    assert a.payable == 4708.2
    assert a.disputed_amount == round(5310 - 4708.2, 2)


def test_timely_objection_moves_the_clock():
    c = clock.compute_clock(date(2026, 10, 22), None, date(2026, 10, 25), date(2026, 11, 2))
    assert c.acceptance == date(2026, 11, 2) and c.pay_by == date(2026, 11, 17)
    paused = clock.compute_clock(date(2026, 10, 22), None, date(2026, 10, 25), None)
    assert paused.pay_by is None
    late = clock.compute_clock(date(2026, 10, 22), None, date(2026, 11, 20), date(2026, 11, 25))
    assert late.pay_by == date(2026, 11, 6)


def test_written_terms_capped_at_45_for_mse():
    c = clock.compute_clock(date(2026, 10, 1), 60)
    assert c.period_days == 45 and c.pay_by == date(2026, 11, 15)


def test_non_mse_uses_agreed_terms_uncapped():
    c = clock.compute_clock(date(2026, 10, 1), 60, statute_applies=False)
    assert not c.statute_applies and c.pay_by == date(2026, 11, 30) and c.appointed_day is None


def test_interest_only_after_pay_by():
    assert clock.statutory_interest(10000, date(2026, 11, 6), date(2026, 11, 6)) == 0
    i = clock.statutory_interest(10000, date(2026, 11, 6), date(2026, 12, 6))
    assert 150 < i < 165  # 3 x 6.25% a year, one month


def test_overdue_mse_bill_flags_43bh():
    a = clock.analyse(original(), date(2026, 12, 1))
    assert a.days_left < 0 and a.interest_so_far > 0 and a.at_risk_43bh


def test_trading_only_supplier_is_outside_the_statute():
    p = Party(name="X", category=Category.SMALL, activity=clock.Activity.TRADING_ONLY)
    assert not p.statute_applies


def test_43bh_turns_on_the_year_end_not_just_the_pay_by_date():
    p = original()  # invoice 24 Oct 2026, pay by 6 Nov 2026, FY 2026-27
    a = clock.analyse(p, date(2026, 11, 1))
    assert a.sec_43bh == "DUE_BEFORE_YEAR_END" and a.sec_43bh_act_by == date(2027, 3, 31)
    a = clock.analyse(p, date(2026, 12, 20))
    assert a.sec_43bh == "LATE_PAY_BEFORE_YEAR_END" and a.at_risk_43bh
    assert clock.analyse(p, date(2027, 4, 2)).sec_43bh == "DEFERRED"
    assert clock.analyse(p.model_copy(update={"paid_on": date(2027, 1, 10)}), date(2027, 2, 1)).sec_43bh == "PAID_LATE_SAME_YEAR"
    assert clock.analyse(p.model_copy(update={"paid_on": date(2027, 4, 15)}), date(2027, 5, 1)).sec_43bh == "PAID_LATE_DEFERRED"


def test_43bh_pay_by_after_year_end_is_on_track():
    status, act_by = clock.sec_43bh_status(clock.Direction.PURCHASE, True, date(2027, 3, 20),
                                           date(2027, 4, 19), None, date(2027, 3, 25))
    assert status == "ON_TRACK" and act_by == date(2027, 4, 19)
    assert clock.sec_43bh_status(clock.Direction.SALE, True, date(2027, 3, 20), date(2027, 4, 19),
                                 None, date(2027, 3, 25))[0] == "NOT_APPLICABLE"

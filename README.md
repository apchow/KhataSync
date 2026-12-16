<div align="center">

# KhataSync for Paytm

### Pay every supplier bill by its legal date, with credit when cash falls short.

*Entry for the Paytm Build for India AI Hackathon, Bengaluru, December 2026. Theme 3: Credit.*

</div>

---

## In one minute

A small shop on a Paytm QR buys stock on paper. The order, the delivery challan and the GST invoice rarely agree, nobody knows the legal date by which the supplier must be paid, and when a big bill falls due in a slow week the owner pays late or borrows from a moneylender.

KhataSync for Paytm does four things inside Paytm for Business:

| Step | What it does | Where it is in this repo |
|---|---|---|
| **Read the bill** | Reads the order, challan and invoice (photo or text), checks the GSTIN checksum and Udyam mention, and matches the three. A short delivery or a rate rise becomes a dated written objection. | `paytm-credit/paytmkhata/bills.py`, `clock.py`; Android app in `KhataSync-starter/` |
| **Set the clock** | Works out the legal pay-by date under the MSMED Act: 15 days from acceptance with no written agreement, at most 45 with one. A timely objection moves acceptance. Shows Section 16 interest and the Section 43B(h) risk once a bill is late. | `clock.py`, `rules.json` |
| **Forecast cash** | Forecasts the shop's own QR settlements for the next 30 days (median and a 10 to 90% band) and asks whether the bill can be paid on time from takings. | `forecast.py` |
| **Fund the gap** | If it can't, offers a credit sized to the shortfall on that one bill. The partner lender pays the supplier on the pay-by date; the shop repays a small amount each day. A repayment model only approves offers it expects to be repaid on time 95% of the time or more. | `risk.py`, `offer.py`, `explain.py` |

Every result is explained in English, Hindi or Kannada. Sales work too: for a bill the shop raised to its own buyer, it drafts a reminder with the interest owed, the 43B(h) line and a Paytm payment link.

**Why it needs AI:** without reading paper bills, forecasting a shop's own settlements and scoring repayment risk per bill, there is no legal clock to keep and no bill-sized offer, only a standard loan form.

## Run the demo

Needs Python 3.10 or later.

```bash
cd paytm-credit
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
python -m paytmkhata.train          # builds the synthetic data and trains both models, about a minute
uvicorn paytmkhata.api:app --port 8000
```

Open http://localhost:8000. If you skip the training step, the first page load trains the models and caches them in `paytm-credit/.cache/`.

Run the tests:

```bash
cd paytm-credit && python -m pytest -q
```

### Optional: reading bill photos

Photo reading uses Claude (`claude-opus-5-5`) through the Anthropic SDK and is billed per photo. It turns on only when the server has an API key:

```bash
export ANTHROPIC_API_KEY=...        # or run `ant auth login`
```

Without a key the Photo button is hidden and everything else works, including the paste-a-bill box, which reads invoice text with rules.

## A three-minute demo script

1. **Pick a shop.** The top bar lists 12 synthetic Paytm merchants with their average daily takings. Start with *Sri Lakshmi Stores #0*.
2. **Box supplier, 3 days left.** Click *Packaging supplier: short delivery and a rate rise* (Shree Balaji Packaging). The bill check shows 2 mismatches (5 boxes short, rate raised from ₹42 to ₹45), so the shop should pay ₹47,082, not ₹53,100. The clock says pay by 19 Dec 2026, 3 days left. The forecast says the shop can set aside about ₹5,000 from its takings by then, so the offer is: the lender pays the supplier ₹42,100 on 19 Dec and the shop repays about ₹2,000 a day for 21 days.
3. **Raise the objection.** Tick *Raise a written objection*. Acceptance moves to the day the objection was resolved, the pay-by date moves to 28 Dec, the shop can cover more itself, and the credit shrinks to ₹26,100 over 14 days. The objection letter is ready to send.
4. **Switch language.** Pick हिन्दी or ಕನ್ನಡ. The explanation is rewritten for the owner.
5. **Distributor bill.** *FMCG distributor (trader)*: a trading-only distributor is outside the MSMED Act, so the clock uses the agreed 12 days and shows no statutory interest.
6. **Your own sale.** *Your own invoice to a bigger buyer* is a bill the shop raised to Metro Retail. It is 20 days late, so the screen shows the interest owed and a reminder with a Paytm payment link for the owner to send.
7. **Paste a bill.** Click *Pharma stockist bill*, then *Read bill*. The GSTIN checksum passes and the same flow runs on a bill typed in from paper.
8. **Try a weaker shop.** Pick *Shree Hardware #2* or *Jan Seva Chemist #11*, which take in much less a day. The model declines the full amount, says why, and says how much it can cover.

The footer shows how good the models are on synthetic data.

## How good is it?

All numbers below come from synthetic data (see the next section) and are reproduced by `python -m paytmkhata.train`.

| Model | Test | Result |
|---|---|---|
| Settlement forecast (gradient-boosted quantile regression, P10/P50/P90) | Backtest on the last 30 days, 240 shops | Daily error (WAPE) 18.6% vs 22.3% for a same-weekday baseline; 30-day total error 5.4% vs 7.3%; 83% of days inside the 10 to 90% band |
| Repayment model (gradient-boosted classifier) | Out-of-time: 1,920 offers made on the demo day, labelled by the next 33 days, which include business shocks the model never saw | AUC 0.93; on-time rate 97.2% for approved offers against 66.1% for all offers |

## What is real and what is not

- **Merchants and settlements are synthetic.** `data.py` generates 240 shops with weekly rhythm by shop type, a salary-week bump, festival peaks, trends, closed days and noise, plus a hidden 45-day "what actually happened" window with shocks, used only to label training data. Paytm's real input would be each merchant's daily QR and Soundbox settlements, used with consent.
- **Pricing is illustrative.** The fee (0.05% a day) is a placeholder. In the product a partner NBFC underwrites, sets the rate and shows a Key Fact Statement; Paytm acts as the Lending Service Provider under the RBI Digital Lending Directions, and the lender pays the supplier directly.
- **The legal rules are real and cited.** `rules.json` holds the MSMED periods, the 3× bank rate multiple and the RBI Bank Rate of 6.25% (after the policy of 4 Dec 2026). The pay-by date and the 43B(h) figure are planning aids; a CA confirms the tax effect and the exact day count.
- **Bill reading.** The Android app reads photos on the phone (ML Kit OCR, English and Hindi). The web prototype reads pasted text with rules, and photos with Claude when a key is set.

## Repository layout

```
paytm-credit/                 The Paytm prototype (Python, FastAPI, scikit-learn)
  paytmkhata/
    clock.py                  Three-way match, objection, MSMED pay-by clock, interest, reminders
    rules.json                Legal periods and rates, with sources
    bills.py                  Bill fields, GSTIN checksum, text reader, optional Claude photo reader
    data.py                   Synthetic merchants and settlements
    features.py, forecast.py  30-day settlement forecast (P10/P50/P90) and backtest
    risk.py                   Repayment labels, offer features and the repayment model
    offer.py                  Sizes the credit to the shortfall and picks the tenure
    explain.py                Explanations in English, Hindi and Kannada
    samples.py                Demo bills
    models.py, train.py       Training, caching and metrics
    api.py                    API and demo screen
  static/index.html           Demo screen
  tests/                      25 tests, including the KhataSync golden case
KhataSync-starter/            The original KhataSync Android app and laptop companion (Kotlin)
docs/
  CASE-STUDY.md               Detailed case study for the shortlist round
  IDEA-one-page.md            The Stage 1 one-page idea
  KhataSync-for-Paytm-deck.pptx  Pitch deck (PDF copy beside it)
  KHATASYNC-ANDROID.md        The original KhataSync README
```

## API

| Endpoint | What it does |
|---|---|
| `GET /api/meta` | Demo shops, scenarios, sample bills, model metrics, whether photo reading is on |
| `POST /api/analyze` | `{merchant_id, scenario_id or purchase, raise_objection, lang}`: bill check, clock, forecast, decision and reminder |
| `POST /api/read-text` | `{text}`: fields from a pasted invoice, GSTIN check, and a purchase ready for `/api/analyze` |
| `POST /api/read-image` | `{image_b64, media_type}`: the same from a photo, with Claude |

## Open points

- Whether daily repayment can be netted from settlements under the payment aggregator rules, or must go through UPI AutoPay or e-NACH.
- The partner lender's minimum ticket, tenure and pricing.
- The exact day count for the MSMED period, to be confirmed with a CA.

## License

MIT, see `LICENSE`.

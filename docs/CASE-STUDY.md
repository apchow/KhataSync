# KhataSync for Paytm: case study

Paytm Build for India AI Hackathon, Bengaluru, December 2026. Theme 3: Credit.
Team lead: Apoorv. [Add team name and members.]

## 1. Summary

Small shops on Paytm buy stock on paper and pay suppliers on gut feel. KhataSync for Paytm reads the paper, works out the legal date by which each supplier bill must be paid, forecasts whether the shop's own Paytm takings will cover it, and, when they won't, offers a credit sized to that one bill. The partner lender pays the supplier on the pay-by date and the shop repays a small amount each day.

The prototype in this repository runs end to end on synthetic data: bill check, legal clock, 30-day settlement forecast, repayment model, bill-sized offer, and an explanation in English, Hindi or Kannada. On a 30-day backtest the forecast beats a same-weekday baseline (daily error 18.6% against 22.3%), and in an out-of-time test the offers the model approves are repaid on time 97.2% of the time against 66.1% for all offers.

## 2. The customer

**Who:** a kirana, pharmacy, hardware shop, small eatery or small manufacturing unit with a Paytm QR and Soundbox, six months or more of settlement history, and 5 to 30 supplier bills a month between ₹5,000 and ₹50,000.

**A typical week.** Ramesh runs a kirana in Bengaluru and takes about ₹10,000 a day through his QR. On 4 December a packaging supplier delivers 95 boxes against an order for 100 at ₹42. The invoice that follows bills 100 boxes at ₹45. Ramesh has the order slip, a challan with "95 received, 5 damaged" written in Hindi, and the invoice, in three different places. He doesn't notice the gap. He also doesn't know that his supplier is a registered micro enterprise and that, with no written agreement, the law expects payment within 15 days of acceptance. A slow week comes, the bill is late, and he borrows from a local lender at a high rate.

**What goes wrong, in order of cost to the shop:**

1. **Overbilling goes unnoticed.** Matching the order, challan and invoice by hand is slow, so short deliveries and rate rises get paid. In the demo bill that is ₹6,018 on a ₹53,100 invoice.
2. **Nobody knows the legal pay-by date.** Paying late costs compound interest at three times the RBI Bank Rate (Section 16, MSMED Act) and, for the buyer, the tax deduction for that bill in that year (Section 43B(h)). Paying too early ties up cash.
3. **The cash gap is bill-shaped, but credit isn't.** A generic working-capital loan is slow, sized to the shop rather than the bill, and repaid on a calendar that ignores the shop's own takings.

**What the supplier side feels.** Many of these suppliers are small enterprises themselves. Every late payment from a shop is a delayed receivable for them. The same app, used by the supplier, drafts a reminder with the interest owed and a Paytm payment link.

## 3. The legal clock

The clock is the backbone of the product, so it is plain code with cited rules (`paytm-credit/paytmkhata/rules.json`), not a model's guess.

| Rule | Source | In the code |
|---|---|---|
| No written agreement: pay within 15 days from the day of acceptance | MSMED Act 2006, s.15 | `no_agreement_days: 15` |
| Written agreement: the agreed period, never more than 45 days from acceptance | s.15 | `max_agreed_days: 45` |
| A written objection within 15 days of delivery moves acceptance to the day the objection is removed | s.2(b), Explanation | `objection_window_days: 15` |
| Late payment: compound interest with monthly rests at three times the RBI Bank Rate | s.16 | `interest_multiple_of_bank_rate: 3`, `rbi_bank_rate: 0.0625` (after the policy of 4 Dec 2026) |
| A buyer may deduct payments to a micro or small enterprise only in the year they are paid, if paid late | Income Tax Act s.43B(h) | 43B(h) risk flag |
| Covers micro and small enterprises that are not trading-only | Udyam classification | `Party.statute_applies` |

Two things make the clock useful rather than just correct. First, the bill check feeds it: a short delivery becomes a dated written objection, which legally moves the clock. In the demo, raising the objection moves the pay-by date from 19 to 28 December. Second, the clock feeds the credit decision: the date the lender pays the supplier is the pay-by date, not "as soon as possible".

## 4. The product

**Inside Paytm for Business, four screens:**

1. **Bill check.** The owner photographs the order, challan and invoice. AI reads them, checks the supplier's GSTIN checksum and Udyam mention, and matches line by line. Mismatches show with their rupee impact and a ready objection letter.
2. **Pay-by list.** Every open bill with its legal date, days left and, once late, interest so far and the 43B(h) risk.
3. **Cash forecast.** The shop's own daily settlements for the last six weeks and a 30-day forecast with a 10 to 90% band, and the pay-by date marked.
4. **How this bill gets paid.** Either "your takings cover it", or an offer: the amount the shop can set aside, the amount the lender pays the supplier on the pay-by date, the daily repayment and the fee. Or a decline that says why and how much can be covered.

**On the supplier side:** for a bill the shop raised to a bigger buyer, the clock runs the other way. The app shows the interest the buyer owes and drafts a reminder with the 43B(h) line and a Paytm payment link. The owner sends it.

## 5. Where AI does the work

| Job | Approach in the prototype | Why rules alone can't do it |
|---|---|---|
| Read paper bills | Android: on-device OCR (English and Hindi) plus a small on-device model for fields. Web: rules for typed text, Claude vision for photos. | Handwriting, mixed scripts, crumpled paper, many layouts |
| Forecast the shop's own cash | Gradient-boosted quantile regression (P10, P50, P90) on daily settlements, with weekday, month-start, festival and recent-trend features | Every shop has its own rhythm; the bill decision needs a pessimistic case, not an average |
| Decide whether the bill can be repaid on time | Gradient-boosted classifier on offer features: credit size against forecast takings, tenure, volatility, trend, closed days, shop type | A per-bill, per-tenure probability, not a one-off credit score |
| Explain in the owner's language | Templates in English, Hindi and Kannada filled from the decision | An offer the owner doesn't understand is an offer they don't trust |

The legal clock and the money arithmetic stay deterministic. AI reads and predicts; rules decide what the law says and what the numbers add up to.

## 6. How the decision is made

For a bill of amount *B* with pay-by date *D* (code in `offer.py`):

1. Forecast settlements from today to *D*. The shop's own contribution is 25% of the pessimistic (P10) forecast over those days, the share assumed free after its other costs.
2. If that covers *B*, no credit: the screen says so.
3. Otherwise, credit *C* is the shortfall, rounded up to ₹100. For each tenure of 7, 14, 21 and 30 days, price it (0.05% a day, illustrative) and check two things: the daily repayment is no more than 25% of median forecast takings, and the repayment model's probability of on-time repayment is at least 95%.
4. Offer the shortest tenure that passes both. If none passes, search for the largest amount that passes at 30 days and say how much can be covered. Below ₹1,000, decline.

The lender pays the supplier on *D* by UPI, for that specific end use. Repayment starts the next day.

## 7. Evidence from the prototype

**Data.** 240 synthetic merchants across five shop types and eight cities, with a year of daily settlements to 16 December 2026: weekly rhythm by shop type, a salary-week bump, festival peaks, slow trends, closed days and noise. Each shop also has a hidden 45-day future, with business shocks for 4 to 30% of shops depending on how shaky they already were. The future is used only to label training offers and the out-of-time test.

**Forecast backtest** (train to 30 days before the demo day, predict the last 30):

| Measure | Model | Same-weekday baseline |
|---|---|---|
| Daily error (WAPE) | 18.6% | 22.3% |
| 30-day total error | 5.4% | 7.3% |
| Days inside the 10 to 90% band | 83% | n/a |

**Repayment model** (trained on 11,520 historical offers, tested on 1,920 offers made on the demo day and labelled by the next 33 days):

| Measure | Result |
|---|---|
| AUC | 0.93 |
| Brier score | 0.10 |
| On-time rate, all offers | 66.1% |
| Share approved at the 95% bar | 49% |
| On-time rate, approved offers | 97.2% |

The out-of-time test includes shocks the model never saw in training, which is the right stress for a lender. These numbers come from synthetic data and prove the pipeline, not the business; the pilot below is what proves the business.

## 8. Why Paytm, and what it gets

- **Paytm has the best data for this decision.** Daily settlements are the most direct signal of whether a shop can repay a bill over the next three weeks. Paytm already sees them for millions of merchants (5.0 crore registered, 1.57 crore device subscriptions, Q1 FY27 release).
- **It has the rails.** The Soundbox and app reach the owner daily, lending partners already underwrite merchant loans, and UPI pays the supplier on the date.
- **It gets what it doesn't see today.** What the shop owes, to whom, and by when. That bill record improves underwriting for every merchant loan, not just this product, and it brings suppliers, many of them small enterprises, into Paytm as payees.
- **It fits the market.** SIDBI and Crisil put India's MSME credit gap at about ₹30 lakh crore (May 2025), and more than half of Paytm's merchant loan disbursements already go to repeat borrowers.

**Illustrative unit view (assumptions for the pilot to test):** an average financed bill of ₹30,000 for 21 days at 0.05% a day earns a fee of about ₹315 for the lender. That fee is about 1% of the amount lent, so before its cost of funds the lender can absorb a credit loss of at most about 1% of disbursal at this price. On-time repayment of 97% with recovery on most late bills is what makes that plausible, and the pilot measures it directly; the real price is the lender's to set. Paytm's revenue is its sourcing and service fee as LSP, set with the lender.

## 9. Regulation and trust

- **Lending:** Paytm is the Lending Service Provider. A partner NBFC or bank underwrites and books every loan under the RBI Digital Lending Directions: a Key Fact Statement with the all-in annual rate, a cooling-off period, a grievance officer, and disbursal and repayment only between the borrower's and the lender's accounts. Disbursal goes directly to the supplier for a stated end use.
- **Repayment:** UPI AutoPay or e-NACH from the shop's account. Whether repayment can be netted from settlements under the payment aggregator rules is an open question for Paytm's legal team.
- **Data:** explicit consent under the DPDP Act for settlement data and bill images, used only for this purpose. The Android app keeps reading on the phone.
- **Advice:** the pay-by date and 43B(h) figure are planning aids; the shop's CA confirms the tax effect.
- **Fairness:** the repayment model uses cash-flow features, not personal attributes; the pilot reviews approval rates by shop type and city.

## 10. Pilot (45 days)

- **Who:** 500 kirana, pharmacy and small-unit merchants in Bengaluru with a Soundbox and 6+ months of history; one partner NBFC; bills from ₹5,000 to ₹50,000; tenure 7 to 30 days.
- **Metric that proves or kills it:** on-time repayment of financed bills. Target 97% or more; below 93% stops the pilot.
- **Guard metrics:** at least 25% of merchants who get an offer use it once; the share of scanned MSE bills paid by their legal date rises against the first two weeks; overbilling caught per merchant.
- **Weeks 1 to 2:** bill scanning and the pay-by list only, no credit, to set the baseline. **Weeks 3 to 6:** offers on. **Week 7:** review with the lender, retrain on real settlements, decide on scale.

## 11. Risks and how we handle them

| Risk | Mitigation |
|---|---|
| Forecast is wrong in a shock | Decision uses the pessimistic P10, caps the daily repayment at 25% of median takings, and the repayment model is tested out of time on shocks |
| Fake or inflated bills to draw credit | GSTIN checksum and registry check, Udyam check, payment only to the supplier's verified account, limits by bill and by month |
| Owner doesn't trust the offer | Explanation in their language, the amount they cover themselves shown first, no auto-acceptance |
| Supplier pressure or dispute | The objection letter is dated and in writing, which is what the Act recognises |
| Wrong legal reading | Rules in one file with sources, reviewed by a CA before launch |

## 12. What we need from Paytm

- One product manager, two engineers and one credit risk analyst from the lending team.
- Anonymised settlement history for pilot merchants, with consent, to retrain the forecast and the repayment model on real data.
- One NBFC lending partner, an agreed pilot loss buffer, and a CA to review the pay-by rules.

## 13. What is built today

| Part | Status |
|---|---|
| Android app: photo reading (English and Hindi), three-way match, objection, reminders, laptop export | Built for the iQOO Builders Cup (`KhataSync-starter/`) |
| Corrected legal clock with objection handling, interest and 43B(h) | Built and tested (`clock.py`) |
| 30-day settlement forecast with uncertainty band | Built, backtested on synthetic data |
| Repayment model and bill-sized offer | Built, tested out of time on synthetic data |
| Explanations in English, Hindi and Kannada | Built |
| Web demo and API | Built (`paytm-credit/`) |
| Partner lender integration, KFS, UPI AutoPay | Not built; needs a partner |

# KhataSync for Paytm: pay every supplier bill by its legal date, with credit when cash falls short

Paytm Build for India AI Hackathon, Bengaluru (Dec 2026). Stage 1 one-page idea.

## 1. Team and Theme
- Team name: [your team name]
- Members: Apoorv (team lead) [add others]
- Theme: 3. Credit: grow the book and the segments (sub-themes "Credit for the merchant and the micro-enterprise" and "Credit that shows up at the right moment")

## 2. Customer and Problem
A small shop or unit on a Paytm QR and Soundbox buys stock on paper challans and bills, often handwritten in Hindi or a regional language. Three things go wrong. Short or overbilled deliveries go unnoticed because nobody matches the order, the challan and the invoice. The owner doesn't know the legal pay-by date: when the supplier is a micro or small enterprise, the MSMED Act gives 15 days from acceptance without a written agreement and at most 45 with one, and paying late costs interest at three times the RBI bank rate and, under Section 43B(h) of the Income Tax Act, the tax deduction for that bill in that year. And when a big bill falls due in a slow week, the owner pays late or borrows from a moneylender, because a generic loan is slow and sized wrong.

## 3. The Idea
KhataSync, an app Apoorv has already built, turns the paper at the shop counter into dated facts. Inside Paytm for Business it does four things:
1. **Reads the bill.** AI reads a photo of the order, challan and invoice in Hindi or English, checks the supplier's GSTIN and Udyam registration, and matches the three. A short delivery or a rate rise becomes a dated written objection, which moves the legal clock.
2. **Sets the clock.** It works out the legal pay-by date from the delivery or objection date and shows which bills to pay first.
3. **Forecasts cash.** It forecasts the shop's own QR settlements for the next 30 days from its Paytm history and says whether each bill can be paid on time from takings.
4. **Funds the gap.** If not, it offers a credit sized to the shortfall on that one bill. The partner lender pays the supplier by UPI on the pay-by date, and the shop repays in small daily amounts the forecast says it can afford.

Every offer and reminder is explained in the owner's language. AI is the product: without reading vernacular paper bills, forecasting settlements and scoring repayment risk, there is no legal clock to keep and no bill-sized offer, only a standard loan form.

## 4. Market and Capture
- Segment: Paytm's merchant base, 5.0 Cr registered and 1.57 Cr device subscriptions (Paytm Q1 FY27 release, June 2026), starting with stock-buying shops and small units with 6+ months of settlement history.
- Need: SIDBI and Crisil put India's MSME credit gap at about Rs 30 lakh crore (May 2025).
- Capture (planning assumption to be tested in the pilot, not a forecast): if 10% of device merchants scan their supplier bills and 20% of them take a bill credit within 24 months, that is about 3 lakh borrowing merchants, plus a bill record for every scanning shop that improves underwriting for all of Paytm's merchant loans.

## 5. Why Paytm
Paytm already sees each merchant's daily settlements, the best data for a bill-level repayment forecast. It has the merchant relationship through the Soundbox and app, lending partners that underwrite and book merchant loans today, and collection operations. More than half of merchant loan disbursements already go to repeat borrowers (Q1 FY27 release). KhataSync adds what Paytm doesn't see today: what the shop owes, to whom, and by when.

## 6. Regulatory and Partner Route
- Paytm acts as the Lending Service Provider; a partner NBFC or bank underwrites and books every loan under the RBI Digital Lending Directions (Key Fact Statement, cooling-off period, grievance officer).
- Disbursal goes directly to the supplier's bank account for a specific end use; repayment goes to the lender's account through UPI AutoPay or e-NACH.
- Consent under the DPDP Act for settlement data and bill images. KhataSync is a record and reminder tool: the pay-by date and the 43B(h) figure are planning aids, and the shop's CA confirms the tax effect.
- Open questions: whether repayment can be netted from daily settlements under payment aggregator rules, and the lender's minimum ticket and tenure.

## 7. First Pilot (45 days)
500 Bengaluru kirana, pharmacy and small-unit merchants with a Soundbox and 6+ months of history, one partner NBFC, bills from Rs 5,000 to Rs 50,000, tenure 7 to 30 days.
- Metric that proves or kills it: on-time repayment of financed bills. Target 97% or more; below 93% kills it.
- Guard metrics: at least 25% of merchants who get an offer use it once; the share of scanned MSE bills paid by their legal pay-by date rises against the first two weeks.

## 8. What You Need
- People: one product manager, two engineers, one credit risk analyst from Paytm's lending team.
- Data: anonymised settlement history for pilot merchants (with consent) to train the forecast and risk models.
- Partners: one NBFC lending partner; a small budget for the pilot loss buffer agreed with the lender; a CA to review the pay-by rules.

Working prototype: bill reading with GSTIN check, three-way match, the legal pay-by clock, a 30-day settlement forecast, and a bill-sized credit offer explained in English, Hindi and Kannada.

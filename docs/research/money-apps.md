# Best Money Apps for a Beginner Indian Consultant on Android (November 2026)

_Saved from the Kanakku planning chat on 23 November 2026. The facts are as that research found them on 22 November 2026 and were not re-checked. The investing and tax parts are parked until the Work module._

**Bottom line:** Use **Fold** to track spending automatically across all your cards and UPI. Use **Zerodha Coin or Kuvera** for free direct mutual-fund SIPs with automatic step-up. Use **Zoho Invoice (free)** for your monthly invoice, and file your own return on the **Income Tax Department’s portal** or a cheap filing app like **Quicko**. All of these work on an Android phone and with Indian banks.

## TL;DR

- **Spending:** Fold is the best fit for you. It reads your bank accounts (including Federal Bank/Jupiter, ICICI and HDFC) through RBI’s Account Aggregator system and your card alert emails. It supports HDFC, ICICI, Slice and Jupiter cards, and the free plan covers up to 5 cards. Runner-up: **PennyWise AI**, which is open source, reads bank SMS, and keeps everything on your phone.
- **Investing:** Zerodha Coin charges no commission on direct funds and supports automatic step-up SIPs, but it needs a Zerodha demat account. Kuvera (bought by CRED in February 2024, per TechCrunch) is free and needs no demat account. Groww (YC W2018) is the easiest place to start your first SIP.
- **Invoices and tax:** Zoho Invoice is free, has an Android app, supports GST, and can send a recurring monthly invoice automatically. ([zoho](https://www.zoho.com/in/invoice/)) For tax, a consultant earning up to ₹50 lakh a year (₹75 lakh if 95% or more arrives digitally) can usually use the presumptive scheme (old Section 44ADA, now Section 58 of the Income-tax Act, 2025). Under it you pay tax on 50% of what you bill and can pay all your advance tax in one go by 15 March. ([taxsocial](https://taxsocial.pro/article/presumptive-taxpayers-advance-tax-one-instalment-15-march-2027-section-408-2)) GST registration becomes compulsory in Kerala once your yearly billing passes ₹20 lakh. ([calcguru](https://calcguru.in/gst-registration-kerala/))

---

## 1. Best starter stack

| Area | Best pick | Runner-up | Why |
| --- | --- | --- | --- |
| Spending and budget | **Fold** (free; Plus ₹999 a year) | **PennyWise AI** (free, open source) | Fold tracks banks automatically through Account Aggregator and reads card emails, and supports all your issuers. ([fold](https://fold.money/faq)) PennyWise is private, reads SMS offline, and its code is public. ([f-droid](https://f-droid.org/packages/com.pennywiseai.tracker/)) |
| Investing (SIPs) | **Zerodha Coin** | **Kuvera** | Both are free for direct funds and support step-up SIPs. Coin is simple and disciplined. Kuvera needs no demat account and has better goal tracking. ([foliyo](https://foliyo.ai/guides/mf-platforms/)) ([foliyo](https://foliyo.ai/guides/mf-platforms/zerodha-coin-vs-groww-vs-kuvera/)) |
| Invoices | **Zoho Invoice** (free) | Refrens or Swipe (not verified in this research) | Free, GST-ready, recurring invoices, Android app. |
| Income-tax filing | **Income Tax e-filing portal** (free) | **Quicko** (free up to ₹12 lakh income; ₹999 for business/profession income) | ITR-4 for presumptive income is simple. Quicko adds hand-holding. ([quicko](https://quicko.com/personal/for-freelancers-and-proprietors)) |

**Setup order for a beginner:**

1. **Week 1:** Install Fold. Link Federal Bank/Jupiter and any other bank through Account Aggregator, then connect Gmail so it can read card alerts. Do nothing else for a month; just watch where the money goes.
2. **Week 2:** Set up Zoho Invoice and a recurring monthly invoice for your NGO client.
3. **Week 3:** Finish KYC on Coin or Kuvera and start one SIP with an annual step-up, dated a few days after your invoice is usually paid.
4. **Month 2:** Set a simple 50/30/20 budget in Fold based on what you actually spent in month 1. Open a separate “tax pot” (a savings account or liquid fund).
5. **Every quarter:** Check AIS/Form 26AS on the e-filing portal to confirm the NGO’s TDS shows up. **By 15 March:** pay any advance tax due.

---

## 2. Spending and budget

**How automatic tracking works in India (and the privacy trade-offs):**

- **Account Aggregator (AA):** RBI-regulated. You approve a consent request with an OTP, and the app never sees your banking password. You can revoke consent at any time. ([fold](https://fold.money/faq)) This is the safest automatic option. Credit cards are **not** on AA yet, so apps read card alert emails instead. ([fold](https://fold.money/faq))
- **SMS parsing:** works with almost every bank and is instant, but you are giving the app access to read all your SMS. That is only acceptable if the app processes everything on your phone, as open-source PennyWise does. ([github](https://github.com/akshaynexus/pennywiseai-tracker))
- **Manual entry:** most private, but most people give up on it.

| App | Cost | How it gets data | Open source / YC | Status (Nov 2026) | Verdict |
| --- | --- | --- | --- | --- | --- |
| **Fold** | Free (Lite: banks, up to 5 cards, MFs, stocks, EPF, NPS). Plus ₹999/yr, ₹799/quarter, ₹349/month; lifetime ₹24,999 ([fold](https://fold.money/faq)) ([apple](https://apps.apple.com/in/app/fold-expense-tracker-budget/id1626994334)) | AA (Finvu, CAMS Finserv) + Gmail card emails; no SMS ([fold](https://fold.money/faq)) | Closed; backed by Rainmatter (Zerodha’s fund); not YC ([fold](https://fold.money/faq)) | Active; FAQ updated October 2026 | **Best pick** |
| **PennyWise AI** | Free; optional Pro | Bank SMS read on the phone, plus a share sheet | AGPL-3.0, on F-Droid (v2.19.0, Aug 2026) ([f-droid](https://f-droid.org/packages/com.pennywiseai.tracker/)) | Active | **Best open-source pick** |
| **Cashew** | Free (freemium) ([alternativeto](https://alternativeto.net/software/cashew--expense-budget-tracker/?p=4)) | Manual entry, CSV import ([alternativeto](https://alternativeto.net/software/cashew--expense-budget-tracker/?p=4)) | Open source | Recommended as a successor to Ivy Wallet | Good if you want manual-entry discipline |
| **Axio (formerly Walnut)** | Free | SMS | Closed | Part of Amazon’s lending arm; pushes Pay Later and loans ([expanager](https://www.expanager.in/guides/walnut-axio-alternative)) ([tipranks](https://www.tipranks.com/news/amazon-amzn-completes-axio-acquisiton-eyes-direct-loans-to-indian-customers)) | **Avoid** |
| **Ivy Wallet** | — | Manual | GPL-3.0 | **Abandoned** (unmaintained since Nov 2024; repo archived) | Avoid ([github](https://github.com/Ivy-Apps/ivy-wallet)) ([github](https://github.com/iannim/Ivy2Cashew)) |
| Self-hosted (Actual Budget, Firefly III, Sure) | Free + your server | Manual or import | Open source | Not checked in this research | Optional extra for a developer; Android access is through the web UI |

**Fold: pros and cons**

- ✅ Supports 26 banks through AA, including SBI, HDFC, ICICI and Federal Bank. Supports cards from 23 issuers, including HDFC, ICICI, Slice and Jupiter. ([fold](https://fold.money/faq)) That covers your whole setup.
- ✅ Spots transfers between your own accounts and leaves them out of spending, has a Refund Center for money friends owe you, ([fold](https://fold.money/faq)) and detects recurring bills.
- ✅ Read-only access; data stored in India with AES-256 encryption; ISO 27001 certified. Fold says it is a SEBI registered Investment Adviser (INA000018072) and a certified Financial Information User on the AA network. ([fold](https://fold.money/faq)) It also says it does not sell data and earns from subscriptions plus a few partners (Ditto, ZET). ([fold](https://fold.money/faq))
- ⚠ Ratings conflict: Fold’s FAQ says it is rated 4.5 on Google Play (October 2026), ([fold](https://fold.money/faq)) but the live Play listing showed **3.1★** from about 1,470 reviews in November 2026, against 4.6 on the India App Store. ([apple](https://apps.apple.com/in/app/fold-money/id1626994334)) ([google](https://play.google.com/store/apps/details?id=money.fold.marble&hl=en_IN)) Android users seem less happy than iPhone users.
- ⚠ Bank data updates once a day. You get 5 manual refreshes a month on the free plan, and some public-sector banks occasionally stall on AA. Joint accounts aren’t supported. ([fold](https://fold.money/faq)) Cash spends need to be entered by hand. ([pocketadvisor](https://www.pocketadvisor.in/news/best-expense-tracker-apps-india))

**PennyWise AI: pros and cons**

- ✅ No account, no server, no analytics SDKs. ([github](https://github.com/mithiga/pennywise)) Parses SMS from 178 banks across 26 countries, with a long list of Indian banks including Slice and OneCard. ([github](https://github.com/sarim2000/pennywiseai-tracker)) ([github](https://github.com/hitmanM340/pennywiseai-tracker))
- ⚠ Needs SMS permission. Google Play restricts that permission for finance apps, ([spendctrl](https://spendctrl.com/guides/axio-walnut-alternative)) so installing from F-Droid or the GitHub APK may be the more reliable route. Bank SMS formats change, so check the parser covers Federal/Jupiter and ICICI.

**Bank and card built-ins:** Jupiter’s own spend insights only see the Jupiter account. CRED is good for bill reminders and paying card bills, but it is a rewards and payments app, not a budgeting tool. Use these alongside a tracker, not instead of one.

**Which budgeting method suits a beginner:** Start with **50/30/20** (needs/wants/savings) in Fold, using a month of real data. Move to **zero-based/envelope** budgeting (YNAB-style, or Actual Budget if self-hosted) only once you’re tracking consistently. YNAB is paid and has no Indian bank sync, so it isn’t a good primary pick here.

**YC angle (spending):** In YC’s India fintech list (45 companies, November 2026) ([ycombinator](https://www.ycombinator.com/companies/industry/fintech/india)) we found no YC-backed Indian expense tracker. Penny (W2017) was a US tracker that was acquired. ([ycombinator](https://www.ycombinator.com/companies/penny)) Gullak (S2022) automates savings into gold, ([ycombinator](https://www.ycombinator.com/companies/industry/fintech/india)) which is a different job.

---

## 3. Investing: SIPs and portfolio tracking

**Rule #1:** Pick **Direct** plans, not Regular ones (Regular plans pay a distributor commission out of your returns). ([tradingqna](https://tradingqna.com/t/zerodha-coin-charges-in-future/162623)) ([indiainvestments](https://www.indiainvestments.wiki/faqs/mfs/best-mutual-fund-app-for-investments/)) All the platforms below offer direct plans.

| Platform | Cost | Step-up SIP | Demat needed? | Ownership / regulation | Notes |
| --- | --- | --- | --- | --- | --- |
| **Zerodha Coin** | No commission; only stamp duty of 0.005% on purchases ([zerodha](https://support.zerodha.com/category/mutual-funds/understanding-mutual-funds/about-coin/articles/what-are-the-charges-for-using-coin)) | Yes (auto step-up on new and existing SIPs) ([getbelong](https://getbelong.com/blog/best-apps-for-sip-investment/)) | Yes. Demat AMC is free in year 1 for accounts opened from 1 Jun 2026; after that, BSDA accounts pay ₹0 up to ₹4 lakh of holdings, otherwise ₹300 + GST (about ₹354) a year ([zerodha + 2](https://support.zerodha.com/category/account-opening/resident-individual/ri-online/articles/is-there-any-minimum-balance-that-i-have-to-maintain-to-keep-my-account-active)) | Zerodha | Simple and minimalist; units held in demat ([qubera](https://qubera.club/blog/zerodha-vs-groww-vs-kuvera)) ([foliyo](https://foliyo.ai/guides/mf-platforms/)) |
| **Kuvera** | Free, direct, no commission ([getbelong](https://getbelong.com/blog/best-apps-for-sip-investment/)) | Yes | No | Owned by **CRED** since Feb 2024 (TechCrunch); SEBI-registered adviser arm | Best goal tracking among free platforms; the r/IndiaInvestments wiki recommends it for beginners; accepts CAS upload ([foliyo](https://foliyo.ai/guides/mf-platforms/)) ([indiainvestments](https://www.indiainvestments.wiki/faqs/mfs/best-mutual-fund-app-for-investments/)) |
| **Groww** | Zero commission on direct funds ([getbelong](https://getbelong.com/blog/best-apps-for-sip-investment/)) | Yes | Optional | **YC W2018**, now public; Groww says it took 43.6% of new SIP registrations in Jul–Sep 2026 | Easiest first SIP; good if you also want stocks |
| **MF Central** | Free | Yes (called “Top-Up”) ([hisabhkaro](https://hisabhkaro.com/learn/step-up-sip-guide/)) | No | Joint venture of CAMS and KFintech ([monzy](https://blog.monzy.co/mutual-fund-guides/mfcentral-guide-cas-nominee-kyc)) | Still running. In Sept 2025 AMFI only stopped it sharing data with third-party apps ([monzy](https://blog.monzy.co/mutual-fund-guides/mfcentral-guide-cas-nominee-kyc)) ([angelone](https://www.angelone.in/news/mutual-funds/amfi-directs-mf-central-to-halt-sharing-investor-data-with-third-party-apps)) |
| **AMC apps / websites** | Free | Usually | No | Fund houses | Fine, but one app per fund house |

**Pros and cons in one line each:**

- **Coin:** ✅ disciplined, no clutter, pause option. ([getbelong](https://getbelong.com/blog/best-apps-for-sip-investment/)) ⚠ needs a Zerodha account; to change a step-up you typically cancel and restart the SIP. ([garvthakur](https://www.garvthakur.com/Broker/Zerodha/Coin-8)) ([hisabhkaro](https://hisabhkaro.com/learn/step-up-sip-guide/))
- **Kuvera:** ✅ no demat fee, goals, tax reports, imports external funds. ([foliyo](https://foliyo.ai/guides/mf-platforms/)) ([foliyo](https://foliyo.ai/guides/mf-platforms/zerodha-coin-vs-groww-vs-kuvera/)) ⚠ now part of CRED, so watch for upselling.
- **Groww:** ✅ smoothest onboarding, can import external funds via an MF Central OTP. ([foliyo](https://foliyo.ai/guides/mf-platforms/zerodha-coin-vs-groww-vs-kuvera/)) ⚠ the app pushes stocks and F&O; ignore that.

**Portfolio tracking:**

- **Easiest:** Fold (mutual funds, stocks, EPF and NPS in one view), ([google](https://play.google.com/store/apps/details?id=money.fold.marble&hl=en_IN)) or Kuvera/Groww after importing your holdings.
- **Most reliable, works with any app:** download a **Detailed CAS** (Consolidated Account Statement) from CAMS, KFintech or MF Central every few months. Since AMFI told MF Central in September 2025 to stop sharing investor data directly with fintech apps (reported by Business Standard; Business Today linked it to distributor complaints about client poaching), uploading a CAS yourself is the standard workaround. Claims that this broke import on 100+ platforms come from vendors and are unverified.
- **Open source (for a developer):** **casparser** (Python) parses CAMS/KFintech/NSDL/CDSL CAS PDFs and can calculate capital gains. ([github](https://github.com/codereverser/casparser)) **Wealthfolio** (desktop) has a community **CAS Importer** add-on that parses the PDF on your device. ([wealthfolio](https://wealthfolio.app/addons/community/cas-importer/)) There’s also **cas-portfolio**, a self-hosted dashboard. ([github](https://github.com/prsurve/cas-portfolio)) None of these are native Android apps, so treat them as optional extras.

**YC angle (investing):** Groww (W2018) is the standout. **Vouch** (YC Fall 2026) is an AI wealth manager for India that plans to launch in November 2026 *subject to regulatory licensing*, ([dealroom](https://app.dealroom.co/news/note/vouch-raises-500k-from-y-combinator-to-build-an-ai-wealth-manager-for-india)) ([ycombinator](https://www.ycombinator.com/companies/vouchwealth)) so it is too new to rely on. Koshex (S2021) and Paasa (S2024, global equities for wealthy investors) exist ([ycombinator](https://www.ycombinator.com/companies/industry/fintech/india)) ([ycombinator](https://www.ycombinator.com/companies/industry/fintech/india)) but don’t fit a beginner. **Yenmo** (W2024) offers loans against your mutual funds; ([ycombinator](https://www.ycombinator.com/companies/industry/fintech/india)) a beginner should not borrow against SIPs.

---

## 4. Invoices and income tax

### Invoicing tools

| Tool | Cost | Android | Recurring invoices | India/GST | Verdict |
| --- | --- | --- | --- | --- | --- |
| **Zoho Invoice** | Free forever; the current free plan allows 2 users and 500 invoices a year (muft.com; older reviews cite 1,000) | Yes (Play listing updated Oct 2026) | Yes, auto-generated and sent | Yes (Chennai-based Zoho) | **Best pick** |
| Refrens / Swipe / Vyapar / myBillBook | Freemium | Yes | Varies | Yes | Not verified in this research; check current free tiers |
| **Invoice Ninja / InvoiceShelf** (self-hosted) | Free + your server | Mobile web | Yes | Partial | Optional extra for a developer |

**Workflow:** Create the NGO as a customer once, then set up a recurring profile that runs monthly on, say, the 1st. Zoho emails the PDF automatically. When the payment arrives, mark it paid, noting the TDS deducted as a short payment. You can leave out GST fields until you register for GST.

### Tax basics for a consultant (FY 2026-27 = “tax year 2026-27” under the new Act)

The **Income-tax Act, 2025** replaced the 1961 Act from **1 April 2026**. ([pkcindia](https://www.pkcindia.com/blog/tds-on-professional-fees-2026/)) Section numbers changed but the key rules carried over: ([finin2min](https://finin2min.com/articles/presumptive-taxation-income-tax-act-2025-impact.html))

- **Presumptive scheme (old 44ADA → new Section 58):** if your profession is a specified one (technical consultancy, engineering and so on), you can declare **50% of gross receipts** as income, with no detailed books and no audit. ([myfinancialadvisory](https://myfinancialadvisory.com/freelancer-itr-filing)) Limits: **₹50 lakh**, or **₹75 lakh** if cash receipts are 5% or less. ([companymitra](https://companymitra.com/post-income-tax/presumptive-taxation-44ad-44ada-explained/)) ([regitom](https://www.regitom.com/presumptive-taxation-44ad-44ada-ay-2026-27)) Return form: **ITR-4 (Sugam)** for presumptive income (ITR-3 if you use regular books). ([futureproofblog](https://futureproofblog.in/article-freelancer-tax-india)) Check the form name notified for tax year 2026-27 when filing.
- **New regime maths:** income up to **₹12 lakh** pays nil tax after the rebate (old 87A, now Section 156). Under presumptive taxation, 50% of ₹24 lakh is ₹12 lakh, so a consultant with no other income pays roughly **nil tax on gross receipts up to about ₹24 lakh**. Slabs: 0% up to ₹4 lakh, 5% to ₹8 lakh, 10% to ₹12 lakh, 15% to ₹16 lakh, 20% to ₹20 lakh, 25% to ₹24 lakh, 30% above. ([riffit](https://www.riffit.in/blog/44ada-for-freelancers))
- **TDS by the NGO (old 194J → new Section 393):** once the NGO pays you more than **₹50,000 in a year**, it must deduct **10%** for professional services, or **2%** if the work counts as “technical services”. ([figmentglobal](https://www.figmentglobal.com/blogs/tds-on-professional-fees)) ([finaccle](https://www.finaccle.in/blog/tds-on-professional-services-technical-services-under-194j)) IT work is often put in the 2% category, ([tdsguru](https://tdsguru.in/sections/194J.html)) so ask the NGO which code it uses. This TDS appears in your **Form 26AS/AIS**. If your actual tax is nil, you get it back as a refund when you file.
- **Advance tax:** presumptive taxpayers pay **100% in one instalment by 15 March** (Section 408(2)). ([taxsocial](https://taxsocial.pro/article/presumptive-taxpayers-advance-tax-one-instalment-15-march-2027-section-408-2)) Other taxpayers pay 15/45/75/100% by 15 June, 15 Sept, 15 Dec and 15 March. ([taxaj](https://www.taxaj.com/learn/income-tax-filing-for-freelancers-india/)) Advance tax is only due if your tax after TDS is ₹10,000 or more; if you pay late, interest is charged under the old 234B/234C rules. ([clevercoins](https://clevercoins.org/section-44ada-presumptive-taxation-for-professionals/))
- **GST:** Kerala is a normal-category state, so you **must register once your aggregate yearly turnover from services passes ₹20 lakh** (₹10 lakh applies only in Manipur, Mizoram, Nagaland and Tripura). ([calcguru](https://calcguru.in/gst-registration-threshold-checker/)) You have 30 days to apply. ([godrejcapital](https://www.godrejcapital.com/media-blog/knowledge-centre/gst-registration-limits)) ([registerkaro](https://www.registerkaro.in/post/gst-registration-for-consultancy-services)) GST on professional services is 18%. ([pkcindia](https://www.pkcindia.com/blog/gst-for-professional-services/)) Note the gap: GST becomes compulsory at ₹20 lakh, *before* the roughly ₹24 lakh point where income tax would start.
- **Filing deadline:** for non-audit business or professional returns (ITR-3/ITR-4), recent guidance gives **31 August**. ([cleartaxadvisors](https://cleartaxadvisors.in/itr-filing-2026-27/)) Confirm the date for tax year 2026-27 on the portal.

### Filing tools

| Tool | Cost | Best for |
| --- | --- | --- |
| **Income Tax e-filing portal** | Free | ITR-4 with pre-filled data; AIS/26AS checks; paying advance tax (Challan) |
| **Quicko** | Basic free (income up to ₹12 lakh, salary/house property/other sources). **Essential ₹999** (adds business/profession income and capital gains, up to ₹24 lakh). Elite ₹1,299. Expert-filed presumptive ITR ₹3,999 | Self-filing with an advance-tax calculator ([quicko](https://quicko.com/personal/for-freelancers-and-proprietors)) |
| **ClearTax (Clear, YC W14)** | Self-filing ITR-1/ITR-4 from about ₹299. Expert-assisted presumptive plan ₹2,499 + taxes (listed for receipts under ₹50 lakh) | Hand-holding; prices rise near the deadline ([fiknow + 2](https://fiknow.in/income-tax/cleartax-vs-quicko/)) |
| TaxBuddy, Tax2win | Paid, expert-assisted | Not price-verified here |

**When to see a CA:** in your first year, to confirm your work counts as a “specified profession” under Section 58, choose between the old and new regime, and decide on GST. A one-off consultation usually pays for itself.

---

## 5. “Best ways”: habits that work

**Tracking across several cards and UPI:**

- Put everything through **one view** (Fold). Connect the Gmail account that receives *all* your card alerts. If an issuer emails a different inbox, set up auto-forwarding.
- Do a **2-minute daily review** (fix wrong categories) and a **monthly review** on the 1st.
- **Pay every card in full** on autopay from Jupiter/Federal. Turn on Fold’s bill tracking or CRED reminders so you never pay late-payment interest.
- Cut down to **2–3 cards in active use**. More cards mean more leaks.

**Automating SIPs right after you’re paid:**

- **Pay yourself first:** set the SIP date 3–5 days after the NGO usually pays.
- Turn on **automatic yearly step-up** (10% is common), timed to when your fee goes up.
- Use an **auto-pay mandate** (UPI AutoPay or e-NACH), so no manual action is needed.

**Consultant tax pot and invoice/TDS tracking:**

- When each payment lands, move a fixed percentage into a separate “tax pot” (a second savings account or a liquid fund). Under the presumptive scheme, 10–15% of each receipt is a conservative cushion at higher income levels. Below about ₹24 lakh of receipts in the new regime you may owe nothing, but keep the habit.
- Keep a simple sheet listing month, invoice amount, TDS deducted and amount received, and check it against **AIS/26AS every quarter**. Ask the NGO for its quarterly TDS certificate.
- Put **15 March** (advance tax) and the ITR deadline in your calendar.

---

## 6. Tools to avoid, and red flags

- **Ivy Wallet:** abandoned. Developers stopped maintaining it in November 2024 and the repo is archived. Move to Cashew; an open-source Ivy→Cashew CSV converter exists. ([github](https://github.com/Ivy-Apps/ivy-wallet)) ([github](https://github.com/iannim/Ivy2Cashew))
- **Axio (formerly Walnut):** now part of Amazon’s lending business (Business Standard reported on 4 September 2025 that Amazon had completed its $200 million acquisition after RBI approval; the figure came from people familiar with the deal). Users say the old tracker has been buried under Pay Later and loan offers. ([appinfohub](https://appinfohub.net/app/app-walnut-daamitt-com)) Don’t use it for budgeting.
- **Apps that ask for your net-banking password**, or closed-source apps asking for SMS access while selling loans. Prefer AA-based or on-device open-source apps.
- **Third-party sites saying “MF Central is shut down”** (for example casparser.in, which sells a replacement). ([casparser](https://casparser.in/)) ([casparser](https://casparser.in/blog/mfcentral-shutdown-what-to-do/)) Only the data-sharing API was stopped; the investor site still works. ([monzy](https://blog.monzy.co/mutual-fund-guides/mfcentral-guide-cas-nominee-kyc)) ([angelone](https://www.angelone.in/news/mutual-funds/amfi-directs-mf-central-to-halt-sharing-investor-data-with-third-party-apps))
- **Borrowing against your SIPs** (Yenmo-style loans) or F&O nudges in investing apps: not for beginners.
- **Pre-launch apps** like Vouch: wait until they hold the required SEBI licence and have a track record.

## 7. Privacy and safety checklist

- Use **SEBI-registered** platforms (Coin, Kuvera, Groww, MF Central) and **RBI-regulated AA** apps for bank data. Check registration numbers on the SEBI/RBI websites.
- Review Android **app permissions**. Only give SMS permission to an app that processes data on your phone.
- Every few months, **revoke AA consent** you no longer need through Finvu or CAMS Finserv. ([fold](https://fold.money/faq))
- Turn on app lock or biometrics, and never share OTPs over the phone.
- Your CAS PDF and AIS contain your PAN and full holdings, so store them encrypted.

## Caveats

- **Reddit:** we could not pull verbatim, recent quotes from r/IndiaInvestments, r/personalfinanceindia or r/CreditCardsIndia for this report. The community view here comes from the r/IndiaInvestments wiki (which recommends Kuvera for beginners and Groww for stocks plus funds), ([indiainvestments](https://www.indiainvestments.wiki/faqs/mfs/best-mutual-fund-app-for-investments/)) app-store reviews and developer forums. Read recent threads yourself before paying for anything.
- Prices, ratings and tax-form names change. Tax facts above come mostly from Indian tax-practice explainers that match the new Act’s section mapping. **Confirm on incometax.gov.in** before filing, especially the ITR form name for tax year 2026-27 and whether the NGO deducts at 10% or 2%.
- Not checked here: Money Manager (Realbyte), Wallet by BudgetBakers, Monefy, INDmoney, ET Money, Paytm Money, Refrens, Swipe, and the self-hosted budget apps.
- This is research on tools, not personal investment or tax advice. For fund choice or a full financial plan, use a **SEBI-registered investment adviser**; for Section 58 eligibility, regime choice and GST, use a **chartered accountant**.

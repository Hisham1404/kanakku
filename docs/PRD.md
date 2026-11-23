# PRD: Personal Money App for India (Android)

Nov 22, 2026 · @Hisham

_Exported from the Kanakku PRD doc on 23 November 2026 for use in Claude Code. The doc is the source of truth: export it again after it changes. Phase 0 (Baseline) was removed from this copy on 23 November 2026; the doc still has it._

## Summary

Yes, you can build this. The working name is Kanakku, and after your answers on 22 November the plan is a native Android app written in Kotlin.

- **What it is:** a private app that reads the bank and card SMS already on your phone and turns them into one ledger across 3 bank accounts, 3 credit cards and UPI.
- **What it answers first:** how much have I spent this month, and how does that compare with earlier months. That picture is the spendline.
- **Where AI helps:** categories that learn from your corrections, cleaner merchant names and plain statistics on your own ledger. A language model is used only for messages the parser cannot read.
- **What comes later:** spending limits, once 3 to 4 months of your own data exist, and after that the invoice and tax tools.
- **How it stays buildable:** one user (you), one phone (a Galaxy S25 Ultra), all data on the device and no server.

Two cautions before you start:

1. **Do not wait for the app to start tracking.** Install an existing tracker this week. It gives you a spending baseline now and a ledger to test your parsers against.
2. **Building for yourself and releasing to others are different projects.** The first is a few months of weekends. The second runs into Google Play's SMS rules and bank-data regulation, covered in the privacy section. You have parked that decision.

The plan has three steps: **See** (every transaction in one place), **Understand** (the spendline, card bills and patterns) and **Control** (limits and goals chosen from your own data).

## The whole app in one chart

This chart follows a bank SMS from its arrival to the screens you look at, and shows where each feature sits.

```mermaid
flowchart TD
  subgraph SETUP["Step 1: set up once"]
    A1["Install over USB, allow SMS access"] --> A2["First scan of the whole SMS inbox"]
    A2 --> A3["Name the accounts and cards it found"]
    A3 --> A4["Turn on the app lock"]
  end

  subgraph CAPTURE["Step 2: capture"]
    B1["New bank or card SMS"]
    B2["Catch-up scan when the app opens"]
    B3["Quick add for cash"]
    B4["Statement file import"]
  end

  subgraph READ["Step 3: read each message"]
    C1{"Known sender, not OTP or promo?"}
    C2["Parser: one template per bank"]
    C3["Match the account, remove duplicates"]
    C4{"What kind is it?"}
    C5["Unknown messages queue"]
    C6["Phone AI drafts a parse, strict checks"]
  end

  subgraph LABEL["Step 4: label each spend"]
    D1["Clean the merchant name"]
    D2["Your rules and past corrections"]
    D3["Merchant dictionary and fuzzy match"]
    D4["Small learned model"]
    D5{"Any layer confident?"}
  end

  E1(["Review inbox: you confirm or fix"])
  F1[("Encrypted ledger, only on the phone")]

  subgraph SMART["Step 5: what the app works out"]
    H1["Spendline and month-end projection"]
    H2["Recurring payments and next dates"]
    H3["Fee, duplicate and unusual-spend flags"]
    H4["Card bills, due dates, reminders"]
    H5["Statement check for gaps"]
    H6["Weekly summary in plain words"]
  end

  subgraph SEE["Step 6: what you see"]
    G1["Home"]
    G2["Transactions"]
    G3["Cards"]
    G4["Insights"]
    G5["Widget and notifications"]
  end

  subgraph LATER["Later releases"]
    I1["Limits and safe-to-spend"]
    I2["Goal pots and payday routine"]
    I3["Invoices and tax tools"]
    I4["Investments"]
  end

  J1["Encrypted backup and CSV export"]
  X1["Ignored"]

  A2 --> C1
  A4 --> B1
  B1 --> C1
  B2 --> C1
  C1 -- No --> X1
  C1 -- Yes --> C2
  C2 -- Parsed --> C3
  C2 -- "No template fits" --> C5
  C5 --> C6
  C6 -- "Checks pass" --> E1
  C5 -. "You add a template" .-> C2
  C3 --> C4
  C4 -- "Transfer, card bill, income, fee" --> F1
  C4 -- "Spend or refund" --> D1
  D1 --> D2 --> D3 --> D4 --> D5
  D5 -- Yes --> F1
  D5 -- "Not sure" --> E1
  E1 --> F1
  E1 -. "Each fix teaches the app" .-> D2
  B3 --> F1
  B4 --> H5
  F1 --> SMART
  SMART --> SEE
  F1 --> J1
  SEE -. "After 3 to 4 months of data" .-> LATER

  classDef ai stroke:#2f6fde,stroke-width:3px
  classDef you stroke:#d97706,stroke-width:3px
  class C6,D2,D3,D4 ai
  class A3,E1 you
```

- **Blue outline:** steps where the app learns or uses AI.
- **Orange outline:** steps where you decide.
- **Dotted arrows:** feedback, or steps that come later.

The full feature list, release by release, is in the Features section. The AI steps are explained in the AI section.

## Your pain points

The core problem is that your money is spread across too many places for you to see one true monthly number.

| Pain point | What happens today | What the app must do |
| --- | --- | --- |
| No single view | Money moves through 3 bank accounts, 3 credit cards and UPI. Each app shows only its own slice. | One ledger and one total across all of them. |
| No real monthly number | You do not know what a normal month costs, so any budget is a guess. | Capture every transaction automatically and show the month's true total. |
| Credit cards hide spending | A card spend leaves no gap in your bank balance until the bill arrives. Three cards mean three billing cycles and three due dates. | Count card spends on the day they happen. Show each card's unbilled amount, bill and due date. |
| Double counting | Paying a card bill, or moving money between your own accounts, looks like spending in a simple tracker. | Detect self-transfers and card payments and keep them out of spending. |
| Small UPI payments vanish | Dozens of small payments a week are easy to forget. | Capture them automatically, then check against statements to find gaps. |
| Income arrives by invoice | You bill one client each month, and no employer handles your tax. | Tag income as it arrives. Invoice and tax tools come later. |
| Several goals, one income | You are starting to save and invest from scratch, with more than one goal competing for the same money. | A spendline first. Limits and goal pots follow after 3 to 4 months of your own data. |
| Tracking by hand does not last | Most people give up on manual entry, as the research noted. | Review instead of data entry: under two minutes a day. |

The first two rows come first. Until the app shows one monthly number you trust, nothing else in this document matters.

## What existing apps get right, and the gap

Most tracking features you need already exist somewhere; what does not exist is one private app that joins them to the consultant side of your money. Everything in this table comes from the research report in this chat (22 Nov 2026) and the PennyWise GitHub page.

| App | What it gets right | Where it falls short for you |
| --- | --- | --- |
| Fold | Automatic bank data through Account Aggregator plus card alert emails. Spots transfers between your own accounts. Detects recurring bills. | Bank data refreshes once a day. Closed source. Play Store rating was 3.1 from about 1,470 reviews. Nothing for invoices or TDS. |
| PennyWise AI | Open source under AGPL-3.0. Reads bank SMS on the phone, with no account. Also has budgets, subscription alerts, widgets and an app lock. | Bank SMS formats change, so its parsers need constant upkeep. No invoice, TDS or tax features are listed. |
| Cashew | Clean manual entry and budgets. Open source. | Manual entry only. |
| Zoho Invoice | Free recurring invoices with an Android app. | Does not see your bank. You mark payments and TDS by hand. |
| Coin, Kuvera, Groww | Free direct mutual-fund SIPs with step-up. | They are where you invest. Your app should track them, never replace them. |
| Axio (was Walnut) | Was a popular SMS tracker. | Now part of a lender, with loan offers pushed over the tracker. |
| Ivy Wallet | Was a well-liked open-source tracker. | Abandoned in November 2024. |

**Patterns to copy**

- Automatic capture, because manual entry gets abandoned.
- Self-transfer detection, so spending totals are honest.
- On-device processing with no sign-up.
- Recurring-bill detection and due-date reminders.
- Read-only access: the app never moves money.
- Full export at any time, so an abandoned app never traps your data.
- No loans and no ads. Axio shows how fast that destroys trust.

**The gap you can use**

1. No tool in the research links an invoice to the payment that actually lands, the TDS that was cut and the tax you should set aside.
2. In the research, only PennyWise was both automatic and private, and it stops at tracking. Keep your own copy of those basics narrow, and spend your effort on what it lacks.
3. Every existing app is built for the average user. Yours can follow the exact way you run your money.

## Goals, non-goals and success measures

Version 1 succeeds when you can answer "what did I spend this month?" from the app and trust the answer.

| # | Goal | How you will know |
| --- | --- | --- |
| 1 | See everything | 95% or more of a month's transactions are captured automatically, checked against your statements. |
| 2 | Honest totals | No self-transfer or card bill payment is counted as spending in that month's check. |
| 3 | Low effort | Daily review takes under 2 minutes. Nothing sits in the review inbox for more than a week. |
| 4 | Understand before limiting | Every month has a spendline. After 3 to 4 months you can say what a normal month costs and pick a limit from your own data. |
| 5 | No missed card bills | Every card bill is paid on or before its due date. Reminders arrive 5 and 2 days ahead. |
| 6 | Income visible | Each month's client payment is tagged as income, so the app shows income beside spending. |
| 7 | Private by design | No account, no server, encrypted storage, app lock and a full export that works. |

**Non-goals for version 1**

- Moving money or making payments. The app is read-only.
- Bank logins, screen scraping or Account Aggregator links.
- iPhone support. iOS does not let apps read the SMS inbox.
- Investment advice, fund picks or tax filing. The app tracks and reminds only.
- Cloud sync, multiple users or shared accounts.
- Supporting every Indian bank. Version 1 supports only the banks and cards you use.
- Loans, ads, credit-score features or selling data. These are out in every version.

## Who it is for, and how to leverage your situation

Build for one user first: you. Your own setup is the best test bed you will get, and the research found no single app that covers all of it.

**Primary user for version 1: you**

- An independent consultant who bills one client each month.
- 3 bank accounts (ICICI, SBI, Slice) and 3 credit cards (ICICI, Slice, Jupiter Edge+ on CSB Bank), with heavy UPI use.
- New to budgeting and investing, and wants automation instead of data entry.
- A developer with a Samsung Galaxy S25 Ultra, ready to learn Kotlin for this.

**Later users, only if version 1 proves itself**

| Stage | Who | Gate before you start it |
| --- | --- | --- |
| Friends | 3–5 freelancers or consultants you know | You have used the app daily for 60 days. |
| Open source | Developers and privacy-minded users | Others can add a bank parser easily, and nothing personal is in the repository. |
| Product | Indian freelancers and consultants in general | Strangers still use it after 30 days, and you have accepted the store review and support workload. |

**Six ways to use what you already have**

1. **You are the user.** Every pain point above is a test case you live with daily, so you need no user research.
2. **You can prove privacy.** A closed app can only promise it. You can keep data on the device and publish the code.
3. **The consultant loop is open ground.** Tracker apps stop at spending, and invoice apps stop at the invoice.
4. **Open-source work shortens the path.** Run PennyWise beside your build and compare the two ledgers to test your parsers.
5. **It is career leverage with zero users.** A shipped Android app with on-device parsing and encryption is a strong portfolio piece.
6. **If it becomes a product, charge for it honestly.** A one-time or yearly Pro unlock, never loans, ads or data.

The trap to avoid is building for everyone on day one. Covering every bank, passing store review and answering support requests would use up the weekends your own version needs.

## Getting the data in

Bank and card SMS, parsed on the phone, is the right main source for version 1. Statement files are the check that keeps it honest.

| Source | What it gives | The catch | Decision |
| --- | --- | --- | --- |
| Bank and card SMS | Debits, credits, UPI, card spends, bill alerts and often the balance, within seconds. Old messages give you history on day one. | Formats differ by bank and change over time. Some small payments get no SMS: since June 2024, HDFC Bank has sent UPI SMS alerts only above ₹100 spent or ₹500 received ([Business Standard](https://www.business-standard.com/finance/personal-finance/hdfc-bank-to-stop-sms-alerts-for-upi-payments-up-to-rs-100-check-details-124052901252_1.html)). | **Main source in the MVP** |
| Statement files (CSV, XLS, PDF) | The bank's own complete record. | You download them by hand. PDF layouts are fiddly and often password-protected. | **Monthly check from release 2**, CSV first |
| Manual entry | Cash and anything missed. | Depends on you remembering. | **In the MVP**, as a 5-second quick add |
| App notifications | UPI and bank app alerts, including small payments that get no SMS. | Needs notification access, which Android restricts for sideloaded apps until you unlock it ([Android Authority](https://androidauthority.com/android-15-restricted-settings-sideloading-3481098)). | **Later**, if statement checks show real gaps |
| Email alerts (Gmail) | Card and UPI alerts, e-statements. | Reading Gmail needs a restricted permission. Personal use is exempt, but a public app needs Google verification that can take several weeks ([Google](https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification)). | **Later** |
| Account Aggregator | Clean bank data with your consent. | Only an entity regulated by a financial regulator can receive the data ([Department of Financial Services](https://financialservices.gov.in/account-aggregator-framework)). A solo developer cannot. The research also found credit cards are not covered. | **Out of scope** unless this becomes a licensed company or partners with one |
| CAS statement | Full mutual-fund holdings and transactions. | It arrives as a PDF, and the known open-source parser is written in Python. | **Later**, with investments |

**How one SMS becomes a transaction**

1. **Filter.** Keep messages from known bank and card senders. Drop OTPs and promotions.
2. **Parse.** A template for that bank pulls out the amount, direction, last 4 digits, merchant or UPI ID, date, reference number and balance.
3. **Match.** Link it to one of your accounts by the last 4 digits. Cards you have not added are ignored.
4. **De-duplicate.** The same payment can arrive twice. Compare reference number, amount and time.
5. **Classify.** Spend, income, self-transfer, card bill payment, refund, fee, investment or cash withdrawal.
6. **Categorise.** Merchant rules first, then your own past corrections.
7. **Review.** Anything uncertain goes to the review inbox. Messages no template understands go to an unknown queue, so nothing is lost.

**Rules that keep the numbers trustworthy**

- Store the original SMS with every transaction, so you can always see where a number came from.
- Give each parser a version, and re-run old messages when a template improves.
- Build a test file of your own real messages, with account numbers removed, and run it on every change.
- Match the bank code inside the sender name, not the whole sender string, because prefixes and suffixes vary.
- Store money as whole paise in integers, never as decimals.

**Cases the parser must handle:** UPI paid from a RuPay credit card, refunds and reversals, declined payments, EMI conversions, foreign-currency spends, autopay debits for SIPs and subscriptions, cashback credits and ATM withdrawals.

**Parser order:** ICICI savings and the ICICI credit card first, then SBI, then Slice bank and the Slice card, then the Jupiter Edge+ card. [PennyWise](https://github.com/sarim2000/pennywiseai-tracker) lists ICICI Bank, State Bank of India, Slice and Jupiter among its supported senders, so its ledger is a good check for those. It does not list CSB Bank, so expect to work out the Edge+ templates on your own.

**History for free:** the first inbox scan turns months of old messages into transactions. You may have several months of spendline on day one, to be trusted only after a statement check.

## Features by release

There are three releases, and each one is useful on its own: See, Understand and Control. Limits wait until your own data can set them, and the invoice and tax tools move to later, as you asked.

**Release 1: See (the MVP)**

| Feature | What it does | Priority |
| --- | --- | --- |
| Accounts and cards | Add each bank account and card: name, last 4 digits, and for cards the statement day and due day. | Must |
| SMS capture | One scan of the inbox for history, then live capture of new messages. | Must |
| Parsers for your banks | Templates for ICICI, SBI, Slice and the Jupiter Edge+ card, plus the unknown-message queue. | Must |
| One ledger | Every transaction across all accounts, with search and filters. | Must |
| Honest totals | Detects self-transfers, card bill payments and refunds, and removes duplicates. | Must |
| Merchant cleaning | Turns the many spellings of one merchant into a single clean name. | Must |
| Categories that learn | Your rules, your past corrections, a merchant dictionary and fuzzy matching. Every fix is remembered. | Must |
| Review inbox | Swipe to confirm or fix, with the reason for each suggested category. Target: under 2 minutes a day. | Must |
| Spendline | A running total of spending through the month, drawn against last month. | Must |
| Lock, encryption, export | Biometric lock, encrypted database, CSV export and a full backup file. | Must |
| Quick add | Cash and missed items in about 5 seconds. | Should |

**Release 2: Understand**

| Feature | What it does | Priority |
| --- | --- | --- |
| Spendline analysis | Compare any months, add an average line, and split by category, account or card. | Must |
| Where it goes | Top merchants, biggest days, weekday pattern and month-on-month change by category. | Must |
| Card centre | For each card: unbilled spend, last bill, due date, paid or unpaid. Plus the total you owe across cards. | Must |
| Due-date reminders | Alerts 5 and 2 days before each card due date. | Must |
| Recurring payments | Finds subscriptions, SIPs, rent and EMIs, predicts the next date and flags a price rise. | Must |
| Statement check | Import a CSV statement and flag missing or mismatched transactions. | Must |
| Month-end projection | A range for where the month will end, from your pace and the bills still due. | Should |
| Fee and unusual-spend flags | Late fees, forex markup, duplicate charges and spends far above your usual. | Should |
| Smarter categories | A small model trained on your own labels handles merchants it has never seen. | Should |
| Income view | Tag the client's payment as income, then show income beside spending for each month. | Should |
| Home-screen widget | This month's spend and the next bill, without opening the app. | Should |
| Weekly summary | A Sunday notification in plain words: what changed and which merchants caused it. | Could |
| Rescue for unreadable SMS | The phone's built-in AI drafts a transaction from an SMS no template understands, and you confirm it. An experiment. | Could |

**Release 3: Control (after 3 to 4 months of clean data)**

| Feature | What it does | Priority |
| --- | --- | --- |
| Suggested limits | Shows your typical week and month from history, so you choose a limit from real numbers. | Must |
| Safe-to-spend | Once you set a limit, the home screen shows what is left for the week or month. | Must |
| Category caps | Optional caps for the categories that surprised you. | Should |
| Goal pots | Named targets, each with progress. | Should |
| Payday routine | When income lands, a checklist of transfers into your pots, from rules you set. | Should |

Card spends count on the day you buy. Transfers, card bill payments and investments never count as spending.

**Later**

- Work module: invoices, payment matching, a TDS ledger if TDS ever applies, a tax pot and tax-date reminders.
- Investments: SIP debits detected from SMS, holdings from a CAS import and net worth.
- More sources: notifications, email, PDF statements and photos of receipts.
- Tags suggested by simple rules: trips, work costs to claim back and shared expenses.
- Scheduled backup straight to your own Google Drive.
- More banks through community parsers, and a public release.

When the tax tools arrive, rates and dates will be settings you can edit, never fixed in code. The app is a calculator and a reminder, not a tax adviser.

## AI in the app

AI earns its place in Kanakku in a few narrow jobs, and most of them need no large model. The app should remember your corrections, clean merchant names and run plain statistics on your own ledger. A language model is worth trying in only two places, both for messages the normal parser could not read.

This section draws on the AI research report in this chat (23 November 2026). The linked pages were opened and checked directly.

**Three ground rules**

1. **Models label and suggest. The parser supplies the numbers.** Amounts, dates, accounts and direction never come from a model.
2. **Every guess passes a confidence check.** Confident labels go to the ledger. The rest go to the review inbox.
3. **The app works fully with AI switched off.** The AI built into the phone is a beta service that can change or be unavailable.

**AI and smart features, ranked**

| # | Feature | What it does for you | How it works | Release |
| --- | --- | --- | --- | --- |
| 1 | Categories that learn from you | Food, groceries, fuel and the rest fill in by themselves and improve with every fix. | Six layers, explained below. No large model. | See, then Understand |
| 2 | Merchant cleaning | "PAY\*SWIGGY", "SWIGGY LIMITED" and "swiggy.in@axisbank" all become Swiggy. | Text rules, a list of known aliases and fuzzy matching. | See |
| 3 | Recurring payments | Finds subscriptions, SIPs, rent and EMIs, predicts the next date and flags a price rise. | Statistics: the same merchant at least three times, at regular gaps, for a steady amount. | Understand |
| 4 | Fee and unusual-spend flags | Catches late fees, forex markup, duplicate charges and spends far above your usual. | Keyword rules, a duplicate rule and a comparison with your normal spend in that category. | Understand |
| 5 | Month-end projection | Shows where the month is heading, as a range. | Your pace against last month's curve, plus the bills still due. | Understand |
| 6 | Weekly summary in plain words | Tells you what changed and which merchants caused it. | The app computes the facts and fills sentence templates. | Understand |
| 7 | Rescue for unreadable SMS | Turns an SMS no template understands into a draft for you to confirm. | The phone's built-in AI reads it, then strict checks. An experiment. | Understand |
| 8 | Template drafting | Gets a new bank format supported quickly. | On your laptop, an AI model drafts the pattern and its tests from a sample with the numbers removed. You review it. | From the start |
| 9 | Suggested limits | Proposes caps from your own history. | The middle value of your last 3 to 4 months. | Control |
| 10 | Statement and receipt reading | Imports PDF statements and photos of receipts. | Plain file parsing first, on-device text recognition for photos. | Later |

Six of these ten need no AI model at all, and the first needs only a tiny one. The research found that real apps get their accuracy from remembering the user's own choices, not from a bigger model.

**How categorisation decides**

Each spend goes down six layers and stops at the first one that is sure.

| Layer | What it checks | Decides alone? |
| --- | --- | --- |
| 1. Your rules | Rules you write, such as "contains IRCTC means Travel". | Always |
| 2. Your past corrections | The same merchant or UPI ID you labelled before. | Yes, unless you labelled it two different ways |
| 3. Merchant dictionary | A bundled list of well-known Indian merchants. | Yes, marked as a dictionary match |
| 4. Fuzzy match | Names that are almost the same as a known merchant. | At 92% similarity or more |
| 5. Small learned model | A tiny classifier trained on your own labels. It picks up words such as "medicals" or "bakery". | At 85% confidence or more |
| 6. Phone AI, optional | The phone's built-in model picks from your category list. | Never. It only suggests in the review inbox. |

- **Payments to people:** a UPI payment to a person has no knowable category. The app files it under Person, asks you once and remembers that UPI ID.
- **Learning:** every fix is saved, applied to that merchant from then on, and used to retrain the small model in seconds.
- **Reasons:** each category shows why it was chosen, such as "your rule", "you labelled this merchant on 12 Oct" or "similar to Zomato, 93%".
- **Thresholds:** the 92% and 85% figures are starting points. Tune them on your own data.

**The AI tools available on your phone**

| Option | What it is | Cost and limits | Use it for |
| --- | --- | --- | --- |
| Plain Kotlin: rules, memory, fuzzy matching | Your own code | Kilobytes. Instant. Runs in the background. | Layers 1 to 4, from release 1 |
| A tiny classifier in pure Kotlin | A few hundred lines that learn from letter patterns in merchant names | Under 1 MB. Retrains on the phone in seconds. | Layer 5 |
| Gemini Nano through ML Kit | The language model built into the S25 Ultra | No download. Beta. It runs only while your app is open on screen, with a usage quota and inputs under 4,000 tokens ([Google](https://developers.google.com/ml-kit/genai)). | Rescuing unreadable SMS, and optional category suggestions |
| An embedding model you ship | A model of about 165 MB that places similar merchant names close together | A large download and more code | Only if layers 1 to 5 miss too much |
| A general model you ship | For example Gemma 4, at about 2.6 GB | Very large, and slow across a whole inbox | Not needed |
| Cloud AI | A model on a server | The research estimated about ₹4 per 1,000 merchant names. It breaks the no-network rule. | Not in the app |

Gemini Nano can be told to answer with one value from a fixed list, which suits picking a category. That feature is still in alpha ([Google](https://developers.google.com/ml-kit/genai/prompt/android/structured-output)).

**Checks on anything a model reads from an SMS**

- The amount must appear, digit for digit, in the SMS text.
- The last 4 digits must match one of your six accounts or cards.
- The date must be within a few days of when the SMS arrived.
- The words debited, credited, spent or received must agree with the direction.
- The result goes to the review inbox, never straight into the ledger.

**What to skip, and why**

- **A chat assistant.** You ruled it out.
- **Search by meaning.** Filters and plain text search cover the need.
- **Machine-learning forecasts.** Three or four months of history cannot support them. A pace-based range is more honest.
- **AI-written insights from raw data.** The risk of wrong numbers is high. Templates over computed facts are safer.
- **A language model as the main parser.** In one public test on Indian bank SMS, hand-written patterns got 93.5% of messages fully right and an untuned small model got 8.1% ([Spends write-up](https://abdus.net/posts/from-regex-to-a-small-language-model)). A model trained specially for the job reached 99%, so that is a possible later project, not a starting point.
- **Cloud categorisation.** After a month of corrections, the app's own memory should cover most spends.
- **Receipt scanning early on.** SMS already gives the amount and the merchant.

**How you will know it works**

1. Label 300 to 500 of your own transactions by hand. It takes about two hours.
2. Test on the newest month, after the app has learned from the older ones.
3. Measure three things: the share labelled automatically, the share of those that are right, and review items per week.
4. Aim for more than 95% of automatic labels correct, and fewer than about 10 review items a week after the first month.
5. Add one layer at a time. Keep a layer only if it labels more without making more mistakes.

**A one-weekend experiment, once the parsers work**

1. Export three months of parsed transactions and label 300 merchant names.
2. Write the merchant cleaning and the correction memory in the parser module, with a test that replays those 300 in date order.
3. Add fuzzy matching and the tiny classifier, and note the gain from each.
4. Try Gemini Nano on the 50 merchants the earlier layers missed and on 10 SMS from the unknown queue. Park it if it adds little.

## Screens and design

The home screen has one job: show what you have spent this month, and whether that is ahead of or behind your usual pace.

**Four tabs to start**

| Tab | What you see | What you do there |
| --- | --- | --- |
| Home | This month's spend as the largest number, with the spendline under it. Items to review. Next card bills. | Tap anything to drill in. Quick add. |
| Transactions | One list across all accounts, grouped by day, with search and filters. | Swipe to categorise. Open a transaction to see the original SMS. Mark as transfer or split. |
| Cards | Total owed at the top, then one row per card: unbilled, last bill, due date, status. | Open a billing cycle. Mark a bill paid if it was not detected. |
| Insights | Spendline comparisons, categories, merchants and the income view. | Pick months to compare. Filter by account or card. |

A Plan tab for limits and goal pots arrives with release 3. A Work tab arrives with the invoice module.

**The spendline**

_Diagram, not exported: a cumulative line chart. The horizontal axis is the day of the month and the vertical axis is the total spent so far. This month is a bold stepped line that ends at today. Last month is a faint stepped line behind it, running the full month._

When the bold line sits above the faint one, you are spending faster than last month. Below it, slower.

- The horizontal axis is the day of the month. The vertical axis is the total spent so far.
- This month is the bold line. Last month is a faint line behind it, and an average line joins once three months exist.
- A flat stretch means no spending. A steep step is a big day, and tapping it opens that day's transactions.
- One glance tells you whether you are above or below your usual pace, with no budget needed.

**Supporting screens**

- **Onboarding in four steps:** explain the SMS permission, scan messages, name the accounts and cards the scan found, turn on the lock.
- **Review inbox:** one transaction at a time, with a suggested category.
- **Unknown messages:** raw SMS that no template understood. This is your parser to-do list.
- **Settings:** privacy, backup and export, categories and parser versions.

**Design principles**

1. **One number first.** This month's spend and its spendline lead. Everything else is a tap away.
2. **Review, do not enter.** Every screen assumes data arrives by itself. You only confirm or correct.
3. **Show the working.** Each total opens its transactions, and each transaction opens its SMS.
4. **Be honest about gaps.** Show the count of unknown messages and the date of the last statement check.
5. **Private in public.** A hide-amounts switch, a lock on opening and no amounts in notifications by default.
6. **Built for India.** Rupee amounts with lakh grouping (₹1,25,000), day-month dates, and UPI IDs cleaned into merchant names.
7. **Calm.** One accent colour. Red only for an overdue bill. No guilt messages.

**Visual direction**

- Material 3 components, with light and dark themes.
- Large, evenly spaced numerals for money, and one typeface throughout.
- Colour is never the only signal. Pair it with an icon or a label.
- Touch targets of at least 48 dp, and layouts that survive large font settings.
- Version 1 needs only two charts: the spendline and spend by category.

## Tech stack, architecture and data model

Kotlin with Jetpack Compose is the best fit for this app, judged on what the app needs and not on what you already know. Everything hard about it is an Android system feature, and Kotlin is the language those features are built for.

**Why native Kotlin wins here**

| What the app needs | Native Kotlin | Cross-platform (React Native, Flutter) |
| --- | --- | --- |
| Read the SMS inbox and catch new messages while closed | Direct platform APIs. Android still delivers the SMS-received broadcast to a closed app ([Android Developers](https://developer.android.com/guide/components/broadcast-exceptions)). | Needs a native Kotlin module anyway, plus a bridge to maintain. |
| Background catch-up scans and reminders | WorkManager, which is built for this. | Background tasks run through an extra layer, which is where these frameworks are weakest. |
| Home-screen widget | Jetpack Glance, written in the Compose style. | Native code again. |
| Encrypted local database | Room with SQLCipher, with queries checked when you build. | Workable, with more glue. |
| iPhone version | Not possible either way, because iOS apps cannot read SMS. | The main benefit of cross-platform does not apply. |
| A reference to learn from | [PennyWise](https://github.com/sarim2000/pennywiseai-tracker) uses the same stack, so its code reads like yours. | Its code and patterns do not carry over. |

The cost is the learning curve. If you know TypeScript and React, Kotlin will look familiar, and Compose follows the same idea: the screen is a function of state. The plan gives the first two weekends to learning.

Forking PennyWise stays open. It is the same language now, so you can start your own app and later move features into a fork, or send parsers back to it. Its AGPL-3.0 licence matters only if you distribute, which you have parked.

**The stack**

| Layer | Choice | Why |
| --- | --- | --- |
| Language and UI | Kotlin, Jetpack Compose and Material 3, in a single-activity app | Google's recommended way to build Android screens today. |
| Navigation | Navigation 3 | The Compose-native navigation library, stable since November 2025 ([Android Developers](https://developer.android.com/jetpack/androidx/releases/navigation3)). |
| State | ViewModel with StateFlow, and data flowing one way | Screens redraw whenever the database changes. |
| Database | Room 3 with SQLCipher for Android | Room 3 is the current stable line, Kotlin-only and built on coroutines ([Android Developers](https://developer.android.com/jetpack/androidx/releases/room3)). SQLCipher supplies an encrypted driver for it ([SQLCipher](https://github.com/sqlcipher/sqlcipher-android)). |
| Database key | A random key, encrypted by a second key held in the Android Keystore | Jetpack's security-crypto helpers are deprecated, so use the Keystore directly ([Android Developers](https://developer.android.com/jetpack/androidx/releases/security)). |
| SMS | An inbox query for history, and a broadcast receiver declared in the manifest for new messages | New messages arrive even when the app is closed. |
| Background work | WorkManager for parsing, catch-up scans and the daily reminder check | It survives restarts and battery limits better than timers. |
| Parsers | A separate pure-Kotlin module with no Android code | Tests run on your laptop in seconds, with no phone attached. |
| Widget | Jetpack Glance | Stable, and written in the Compose style ([Android Developers](https://developer.android.com/jetpack/androidx/releases/glance)). |
| Lock | AndroidX Biometric | Fingerprint, with the device PIN as fallback. |
| Charts | Draw the spendline yourself on a Compose Canvas | One line chart does not justify a library, and you control every detail. |
| Export and backup | Android's file picker (the Storage Access Framework) | It can save straight into Google Drive with no Drive code. |
| Dependency injection | A hand-written container first, Hilt once that hurts | One thing fewer to learn in the first weeks. |
| Tools | Android Studio, Gradle with a version catalog, KSP | Standard, and what the official courses use. |

For the package name, use a pattern you own, such as `io.github.yourname.kanakku`. Set the minimum Android version close to your own phone's. Supporting old phones can wait until other people use the app.

One check to build in: after the database is created, try to open the file with a plain SQLite tool. It must fail. If it opens, encryption is not on.

**How the parts fit**

_Diagram, not exported. The flow, all on the phone, with no server, no account and no network calls in release 1:_

1. Bank and card SMS: inbox history, then live capture.
2. Parsers, one per bank: amount, account, merchant.
3. Matching: duplicates and transfers. Statement files and manual entry also join here.
4. Categories and rules: learn from the user's fixes.
5. Encrypted ledger: the one source of truth. Uncertain items go to the review inbox, and fixes there become rules in step 4.
6. Screens: Home, Transactions, Cards, Insights.

Statement files and manual entry join at the matching step. Every fix you make in the review inbox becomes a rule for next time.

**Data model**

| Table | Holds | Key fields |
| --- | --- | --- |
| accounts | Bank accounts, cards and cash | type, bank, last4, statement\_day, due\_day |
| raw\_messages | Every financial SMS as received | sender, body, received\_at, parse\_status, parser\_version |
| transactions | The ledger | account\_id, amount\_paise, direction, kind, merchant\_id, category\_id, ref\_no, linked\_txn\_id, status |
| merchants | Cleaned merchant names | display\_name, patterns, default\_category\_id |
| categories, rules | Categories, and "if the merchant matches X, use category Y" | match, action |
| card\_cycles | One row per card statement | statement\_date, total\_due, due\_date, paid\_on |
| budgets | The weekly limit and monthly caps | period, amount\_paise, category\_id |
| pots | Goals | name, target\_paise, target\_date, account\_id |
| recurring | Detected subscriptions, autopay and SIPs | merchant\_id, amount\_paise, cadence, next\_date |
| clients, invoices | The Work module | number, issue\_date, amount\_paise, status, paid\_txn\_id |
| tds\_entries | TDS for each invoice | invoice\_id, quarter, amount\_paise, seen\_in\_26as |
| settings | Tax rates and dates, limits, parser switches | key, value |

Three modelling rules matter most. `linked_txn_id` joins the two sides of a transfer or a card bill payment. `kind` separates spending from everything that only moves money. Migrations exist from the first commit, because the schema will change every weekend.

## Privacy, security and the rules to respect

On your own phone the rules are light. They become real the moment someone else installs the app.

**Security requirements for version 1**

- All data stays on the device. No analytics, no crash reporting that sends data, and no network calls in release 1.
- The database is encrypted with SQLCipher. The key is created on first run and protected by the Android Keystore.
- Fingerprint or PIN lock on opening, auto-lock after a short timeout, and no app content in the recent-apps preview.
- Only financial messages are stored. OTP messages are never stored.
- Backups are encrypted with a passphrase. Android's automatic cloud backup is switched off for the database.
- Notifications show no amounts unless you turn that on.
- Real SMS and statement files never go into Git. Test files have account numbers removed.

**Rules, by situation**

| Situation | Rule | What it means for you |
| --- | --- | --- |
| Developing on your S25 Ultra | Samsung Auto Blocker | It is normally on by default. It blocks app installs from outside the stores and commands sent over USB, which can stop Android Studio from installing your build. Turn it off under Settings, Security and privacy, Auto Blocker while you develop ([Samsung](https://www.samsung.com/ae/support/mobile-devices/protect-your-galaxy-device-with-the-new-auto-blocker-feature/)). |
| Keeping capture alive | Samsung background limits | One UI puts unused apps to sleep. Add the app under Settings, Battery, Background usage limits, Never sleeping apps ([Samsung](https://www.samsung.com/us/support/answer/ANS00088422/)). |
| Your own phone | Android restricted settings | A build installed from a file may show the SMS permission greyed out. Open App info, then the three-dot menu, then "Allow restricted settings" ([Android Authority](https://androidauthority.com/android-15-restricted-settings-sideloading-3481098)). |
| Sideloading in India | Google Play Protect | Since a pilot that began in October 2024, Play Protect in India blocks installs from browsers, messaging apps and file managers when the app asks for SMS access ([Google India](https://blog.google/intl/en-in/products/launching-enhanced-fraud-protection-pilot-in-india/)). Install over USB from Android Studio, as another developer of an SMS app in India does ([Spends write-up](https://abdus.net/posts/from-regex-to-a-small-language-model)). |
| Installing your own builds | Android developer verification | Enforcement began on 30 September 2026 in Brazil, Indonesia, Singapore and Thailand, with a global rollout from 2027. ADB installs are unchanged. A hobbyist tier allows up to 20 devices without identity checks ([Android Developers](https://developer.android.com/developer-verification/guides)). |
| Google Play release | SMS permission policy | SMS permissions are restricted. "SMS-based money management" is a listed exception, but you must declare it in Play Console and pass review ([Google Play](https://support.google.com/googleplay/android-developer/answer/9047303)). PennyWise is on Google Play, so it can be done. |
| Bank data through Account Aggregator | RBI framework | Data goes only to entities regulated by a financial regulator ([Department of Financial Services](https://financialservices.gov.in/account-aggregator-framework)). Not open to an individual developer. |
| Gmail access in a public app | Google restricted scopes | Verification, plus a yearly security assessment if the data touches a server ([Google](https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification)). |
| Other people's data on your server | Digital Personal Data Protection Act and its 2025 Rules | You would owe consent notices, security safeguards, breach notices and erasure on request. The Rules were notified on 14 November 2025 with an 18-month phase-in ([PIB](https://static.pib.gov.in/WriteReadData/specificdocs/documents/2025/nov/doc20251117695301.pdf)). Keeping data on the device means you never hold it. |
| Advice | Investment-adviser and tax rules | Show users their own numbers and reminders. Do not recommend funds or tell anyone what tax to pay. |
| Reusing PennyWise code | AGPL-3.0 licence | An app you distribute that contains its code must be released under AGPL too. Learning from how it works is different from copying it. |

This table is a developer's reading of the rules, not legal advice. Read the linked pages again before any public release, because several of them changed during 2026.

## Build plan and milestones

A first usable version takes about eight weekends, including time to learn Kotlin, and each phase ends at a gate you pass before starting the next. Dates assume 8 to 10 hours a week from 28 November 2026. Treat them as guesses until phase 1 shows your real pace.

_Diagram, not exported: the four phases and their gates, as listed in the table below._

Each diamond is a gate. If you cannot pass it, stay in that phase instead of adding features.

| Phase | Dates | What you build | Gate to pass |
| --- | --- | --- | --- |
| 1. See | 28 Nov 2026 – 17 Jan 2027 | Kotlin basics, SMS capture, parsers for your six accounts and cards, ledger, transfer detection, categories, review inbox, the first spendline, lock and export. | December's ledger matches your statements for 95% of transactions. |
| 2. Understand | 23 Jan – 28 Feb 2027 | Spendline analysis, where-it-goes views, card centre, reminders, statement check, income view, widget. | 30 days of daily use, no card due date missed, and at least 3 months of clean data. |
| 3. Control | 6 Mar – 11 Apr 2027 | Suggested limits from your history, safe-to-spend, category caps, goal pots, payday routine. | Four weeks of living with the limit you chose. |
| 4. Decide | Mid-April 2027 onward | The Work module, investments, more data sources or a public release. | 60 days of daily use, and an honest yes to "would I miss it?" |

**Phase 1, weekend by weekend**

1. **28–29 Nov:** Kotlin basics and your first Compose screens. Android Studio set up, and a sample app running on the S25 Ultra.
2. **5–6 Dec:** the project skeleton with Compose, Navigation 3 and an encrypted Room database. Read the SMS inbox into the raw message table.
3. **12–13 Dec:** the parser module and its tests, starting with ICICI savings and the ICICI credit card.
4. **19–20 Dec:** SBI, Slice bank, the Slice card and the Jupiter Edge+ card. The unknown queue, matching by last 4 digits, duplicate removal.
5. **26–27 Dec:** ledger screen, transaction detail with the original SMS, transfer and card-payment detection.
6. **2–3 Jan:** merchant cleaning, categories from your rules and corrections, and the review inbox.
7. **9–10 Jan:** home screen with the first spendline. Live capture of new SMS and the catch-up scan.
8. **16–17 Jan:** lock, encryption check and export. Check December against your statements by hand, fix what it shows, and start using the app every day.

## Risks and how to handle them

The biggest risk is not technical: it is that building the app replaces managing the money.

| Risk | Why it matters | How to handle it |
| --- | --- | --- |
| Building replaces managing | Coding the app feels like progress on money, and is not. | Start tracking in an existing app this week. Your money habits must work with or without your app. |
| A new stack slows the start | Kotlin, Compose and Room are all new at once. | Two learning weekends are in the plan. Write the parser module early, because it is plain Kotlin with tests and no Android. |
| You lose interest before it is useful | Most side projects stall. | A small MVP, a gate per phase, and daily use from the end of phase 1. |
| SMS formats change or payments get no SMS | Totals drift without any error. | The unknown queue, parser tests, a weekly count of failed messages per bank, a monthly statement check, and gap counts on the home screen. |
| Double counting | Inflated spend makes you stop trusting the app. | Linked transactions for transfers and card payments, tested on real months of your data. |
| The phone stops background capture | One UI puts background apps to sleep, so live capture can miss messages. | Add the app to Never sleeping apps, and re-scan the SMS inbox every time the app opens. The inbox is the record, so nothing is lost. |
| A model invents a number | A language model can output an amount, or a whole transaction, that is not in the SMS. | Models never write amounts. Anything a model reads must pass the checks in the AI section and then go through the review inbox. |
| The phone's AI changes | Gemini Nano access is a beta service with usage limits, and it runs only while the app is on screen. | Every AI feature is optional. The app is complete with rules, memory and statistics alone. |
| Scope creep | Investments, AI and every bank are tempting. | Nothing enters a release unless a goal in this document needs it. |
| Data loss or leak | A lost phone, a corrupt database or a leaked repository. | Encryption, the lock, a monthly restore test of the backup, and no real data in Git. |
| Platform rules change | SMS limits may tighten, and developer verification goes global from 2027. | ADB installs for yourself, statement import as a fallback source, and a policy check before any release. |
| Wrong tax figures later | Rates and thresholds change, and a wrong number misleads you. | When the tax tools arrive, rates live in settings with their source, and a chartered accountant confirms them once a year. |

## Open questions

You answered all nine on 22 November 2026. Two stay parked: the product decision and the TDS check.

| # | Question | Why it matters | Default if you do not decide | Answer |
| --- | --- | --- | --- | --- |
| 1 | What do you code in day to day? | It picks the build path. | Path A, Expo and TypeScript. | Dont check what i know , check which is best for this application , not for me , if kotlin is the best one to use here use it i can study |
| 2 | Personal tool only, or a possible product? | It decides the licence, and whether you may reuse AGPL code. | Personal first. Decide in April 2027. | Decide later |
| 3 | Which banks and cards, in order of use? | It sets the order you write parsers in. Keep this list private. | Start with the two you use most. | Icici , icici credit card , sbi , slice bank and also slice credit card , jupiter edg+ csb cc card |
| 4 | Which phone and Android version? | Restricted settings and battery behaviour differ by brand. | Test on your daily phone from weekend 1. | S25 ultra android |
| 5 | What is your weekly limit, and does the week start on Monday? | Safe-to-spend needs the rule. You choose the amount. | Monday start. Set the amount after one baseline month. | Dont consider min spent now like first we can create a chart spendline and analyse for 3-4 months and we can check |
| 6 | Does your client deduct TDS at 2% or 10%? | Payment matching needs the expected shortfall. The research noted 10% for professional fees and 2% for technical services. | Ask the client, and store the rate per client. | I dont think they will cut tds , if they cuts it will check later |
| 7 | Is making the invoice itself a pain today? | If not, release 3 can skip invoice creation and track only payments, TDS and tax. | Build the TDS ledger and tax pot first, invoices second. | Your wish, i think invoice can be done later |
| 8 | Where do backups go? | A local file is simplest. Your own Google Drive survives a lost phone. | A local encrypted file in the MVP. | Your wish |
| 9 | What is the app called? | You need a package name before the first build. | A working name such as Kanakku, Malayalam for accounts. | Kanakku |

**What your answers changed**

- **Stack:** native Kotlin with Jetpack Compose, chosen on fit for the app. The stack section gives the reasons.
- **Limits:** none for now. The spendline comes first, and limits follow after 3 to 4 months of data.
- **Banks and cards:** parsers for ICICI, SBI, Slice and the Jupiter Edge+ card, in that order.
- **Phone:** the Samsung notes on Auto Blocker and sleeping apps are in the privacy section.
- **Invoices and TDS:** moved to later.
- **Backups:** my call, as you offered. An encrypted backup file saved through Android's file picker, which can point at your Google Drive.
- **Name:** Kanakku.

**Still open**

- **Product or personal:** parked until phase 4. Until then, write your own code instead of copying from AGPL projects, so both paths stay open.
- **TDS:** worth one check instead of an assumption. The research noted that a client normally has to deduct TDS once it pays a professional more than ₹50,000 in a year. Compare one invoice with the amount that reached your bank, and look at Form 26AS on the income-tax portal. If nothing is being deducted, the tax on that income is yours to handle, which is worth one conversation with a chartered accountant.

## Sources

Checked on 22 and 23 November 2026. Facts without a link come from the two research reports earlier in this chat: "Best Money Apps for a Beginner Indian Consultant on Android" and "Kanakku: Choosing On-Device AI for a Private SMS Ledger".

- [Google ML Kit: GenAI APIs](https://developers.google.com/ml-kit/genai): Gemini Nano on the S25 Ultra, the on-screen rule and the usage quota
- [Google ML Kit: get started with direct model access](https://developers.google.com/ml-kit/genai/prompt/android/get-started): the input limit
- [Google ML Kit: structured output](https://developers.google.com/ml-kit/genai/prompt/android/structured-output): fixed-list answers and alpha status
- [Spends write-up, 1 November 2026](https://abdus.net/posts/from-regex-to-a-small-language-model): patterns against small models on Indian bank SMS, and Play Protect
- [Google India blog, 3 October 2024](https://blog.google/intl/en-in/products/launching-enhanced-fraud-protection-pilot-in-india/): Play Protect blocking sideloaded apps that ask for SMS access
- [PennyWise AI on GitHub](https://github.com/sarim2000/pennywiseai-tracker): stack, licence, features and supported banks
- [Android Developers: Implicit broadcast exceptions](https://developer.android.com/guide/components/broadcast-exceptions): SMS delivery to a closed app
- [Android Developers: Room 3 releases](https://developer.android.com/jetpack/androidx/releases/room3): the current stable database library
- [SQLCipher for Android](https://github.com/sqlcipher/sqlcipher-android): encrypted driver for Room
- [Android Developers: Navigation 3 releases](https://developer.android.com/jetpack/androidx/releases/navigation3)
- [Android Developers: Glance releases](https://developer.android.com/jetpack/androidx/releases/glance)
- [Android Developers: Security releases](https://developer.android.com/jetpack/androidx/releases/security): security-crypto deprecation
- [Samsung: Auto Blocker](https://www.samsung.com/ae/support/mobile-devices/protect-your-galaxy-device-with-the-new-auto-blocker-feature/): what it blocks and where to turn it off
- [Samsung: Sleeping apps](https://www.samsung.com/us/support/answer/ANS00088422/): background usage limits
- [Google Play: Use of SMS or Call Log permission groups](https://support.google.com/googleplay/android-developer/answer/9047303): the SMS policy and the money-management exception
- [Android Developers: Android developer verification](https://developer.android.com/developer-verification/guides): rollout dates, the hobbyist tier and ADB
- [Android Authority: Android 15 restricted settings](https://androidauthority.com/android-15-restricted-settings-sideloading-3481098): SMS and notification limits for sideloaded apps
- [Department of Financial Services: Account Aggregator Framework](https://financialservices.gov.in/account-aggregator-framework): who may receive data
- [Business Standard, 29 May 2024](https://www.business-standard.com/finance/personal-finance/hdfc-bank-to-stop-sms-alerts-for-upi-payments-up-to-rs-100-check-details-124052901252_1.html): HDFC Bank's UPI SMS thresholds
- [Google: Restricted scope verification](https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification): rules for Gmail access
- [Press Information Bureau: DPDP Rules, 2025](https://static.pib.gov.in/WriteReadData/specificdocs/documents/2025/nov/doc20251117695301.pdf): notification date, duties and phase-in

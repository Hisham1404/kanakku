# Kanakku: which AI is worth building into a private, on-device SMS ledger (November 2026)

_Saved from the Kanakku planning chat on 23 November 2026. The facts are as that research found them and were not re-checked._

The single most valuable AI feature for Kanakku is transaction categorisation that learns from your own corrections, and the best way to build it is not an LLM: use rules plus a merchant dictionary, then a nearest-neighbour lookup over your own past corrections, with a small on-device model only as a last-resort suggester whose output always goes to the review inbox. Almost everything else that sounds like “AI” in a finance app (recurring payments, anomalies, forecasting the spendline, weekly summaries) is done better by plain statistics and templates, and an on-device LLM earns its place in only two narrow jobs: parsing SMS that your regex templates fail on, and drafting new templates for the unknown-messages queue.

## TL;DR

- **Build first (Release 1–2):** a learn-from-corrections categoriser (rules → merchant dictionary → your own correction memory → optional on-device model, all gated by confidence into the review inbox), plus statistical recurring-payment detection, fee/anomaly flags and a simple month-end projection. None of these need a neural network to be good.
- **On-device AI on the Galaxy S25 Ultra is real but narrow:** Google lists the S25 Ultra as a Gemini Nano 4 device for the ML Kit Prompt API (Beta), but it is foreground-only, quota-limited, under 4,000 input tokens and blocked on unlocked bootloaders. LiteRT-LM with an Apache-2.0 Gemma 4 E2B model (2.58 GB) or a fine-tuned 0.3–0.5B model is the more controllable path for SMS fallback parsing; for categorisation a tiny embedding model or no model at all is enough.
- **Hard rule:** models may label, group and summarise; amounts, dates, account numbers and directions must always come from deterministic parsing, and any model-extracted amount must literally appear in the SMS text before it is accepted. Cloud AI (for example Gemini 2.5 Flash-Lite, roughly ₹4 per 1,000 merchant strings) is not worth breaking the no-network principle in Release 1.

## Verdict and ranked feature list

Your example, “sort the messages into food or anything”, is the right instinct and the right first feature. The research says the winning pattern in real products is not “ask an LLM what category this is” but “remember what this user said last time, and only guess when you have to”. The Firefly III AI categoriser fork, for example, checks the user’s own history first and only calls a model when there is no match, and it returns three outcomes (classified, assumed, needs review) rather than always forcing a category. QuickBooks’ research team found that a simple nearest-neighbour lookup over a user’s own past transactions is “highly effective for repeated transactions”. Personal spending is extremely repetitive, so this matters more than model size.

**Ranked: AI features worth building for Kanakku**

| Rank | Feature | What it does for you | Best technique | Where it runs | Effort (Kotlin beginner) | Release |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Learn-from-corrections categorisation | Food vs groceries vs fuel etc. appear automatically and get better every time you fix one | Rules → merchant dictionary → exact/normalised match on your corrections → fuzzy or embedding nearest-neighbour → optional model suggestion | On-device, no network | Low for rules+memory (1–2 weekends); medium for embeddings | See (rules+memory), Understand (embeddings) |
| 2 | Merchant name cleaning | “PAY\*SWIGGY”, “SWIGGY LIMITED”, “swiggy.in@axisbank” all become “Swiggy” | Normalisation rules + alias table + VPA handle parsing; fuzzy string matching for near-duplicates | On-device | Low–medium | See |
| 3 | Recurring payments and subscriptions | Finds Netflix, SIPs, rent, EMIs; predicts next due date; flags price increases | Group by clean merchant, check interval regularity and amount stability (statistics, not ML) | On-device | Medium | Understand |
| 4 | Fee, charge and anomaly flags | Spots late fees, forex markup, GST on fees, duplicate charges, unusually large spends | Keyword rules for fees + duplicate rule (same amount, merchant, short window) + robust z-score per category | On-device | Low–medium | Understand |
| 5 | Spendline month-end projection | “At this pace you’ll end the month at ₹X” | Pace ratio against last month’s curve, with recurring bills added on their expected dates; show a range | On-device | Low | Understand |
| 6 | Fallback SMS parser for unknown messages | Rescues SMS no regex understands, as a draft for you to confirm | Small on-device LLM with structured output, then deterministic cross-checks | On-device (LiteRT-LM or Gemini Nano) | Medium–high | Understand (as an experiment) |
| 7 | Template drafting from the unknown queue | Proposes a new regex for a new bank format; you approve and add a unit test | LLM at development time (on your laptop or a cloud model, using redacted samples), never auto-deployed | Developer machine | Low | See onwards (developer tool) |
| 8 | Weekly/monthly plain-language summary | “Food was ₹2,100 higher than last month, mostly 3 Swiggy orders on weekends” | Computed facts + sentence templates; optional on-device LLM only to rephrase pre-computed numbers | On-device | Low (templates) | Understand |
| 9 | Self-transfer, card-bill and refund matching | Stops your own transfers and card bill payments counting as spending | Deterministic rules on your own account last-4 digits, amount and time-window matching | On-device | Medium | See |
| 10 | Suggested limits and safe-to-spend | Category caps from your history | Median/percentile of past months, not ML | On-device | Low | Control |
| 11 | Statement and receipt document AI | Imports CSV/PDF statements, CAS files, receipts | Deterministic CSV/PDF table parsing first; ML Kit text recognition for images | On-device | High | Later |

**Skip (for now):** chat assistant, natural-language/semantic search, ML-based forecasting, LLM-generated “insights” without computed facts, cloud categorisation by default, on-device training of neural networks. Reasons are in the “Skip list” section.

## On-device AI options for the Galaxy S25 Ultra

**Comparison (all figures from the named source and date; latency for one transaction is my estimate from the published speeds unless stated)**

| Option | What it is | Size / memory | Speed evidence | Background (WorkManager)? | Maturity / API risk | Kotlin-beginner difficulty |
| --- | --- | --- | --- | --- | --- | --- |
| Rules + alias table + correction memory | Plain Kotlin + Room | Kilobytes | Microseconds per transaction | Yes | You own it; zero risk | Easy |
| Fuzzy matching (Jaro-Winkler / token similarity) in pure Kotlin | String similarity against known merchants | Kilobytes | Sub-millisecond | Yes | Stable | Easy |
| Pure-Kotlin naive Bayes / logistic regression on character n-grams | Tiny classifier retrained on your corrections | Under 1 MB | Microseconds; retrain on device in seconds | Yes | You own it | Easy–medium |
| EmbeddingGemma 2 (270M text) via LiteRT-LM | Sentence embeddings for nearest-neighbour | 165 MB file (Google AI Edge, LiteRT-LM overview, Nov 2026) | 27.1 ms text latency on S26 Ultra CPU, 25.9 ms on GPU | Yes (it is your own process) | LiteRT-LM Kotlin API marked “Stable” | Medium |
| ML Kit GenAI Embeddings API (AICore, EmbeddingGemma 2) | System-managed embeddings + AndroidX AppSearch semantic index | No app-size cost; 768-dim vectors; 256-token input | Not published for S25 Ultra | Docs recommend WorkManager while charging and idle, but the GenAI overview says inference is foreground-only; unclear, test it | **Preview/Alpha**; requires AICore Developer Preview enrolment; Google’s terms forbid Preview services in production | Medium |
| Gemini Nano 4 via ML Kit Prompt API | System LLM, text in, text or typed structured output | No app-size cost; prompt under 4,000 tokens | Not published for S25 Ultra | **No** — `BACKGROUND_USE_BLOCKED` outside the top foreground app | Prompt API Beta (genai-prompt 1.0.0-beta5, Oct 26, 2026); structured output Alpha | Medium |
| FunctionGemma 270M via LiteRT-LM | Tiny Gemma tuned for function calling/extraction | 289 MB, peak 510 MB RAM | On S25 Ultra CPU: 2,238 tokens/s prefill, 154 tokens/s decode, 0.24 s to first token (litert-community model card) | Yes | Stable runtime; Gemma 3-era licence terms | Medium–high (needs fine-tuning to be useful) |
| Gemma 4 E2B via LiteRT-LM | General small LLM, Apache 2.0 | 2,583 MB; 676 MB peak CPU memory on GPU backend | S26 Ultra GPU: 3,808 tok/s prefill, 52 tok/s decode, 0.3 s first token (Google AI Edge, Nov 2026) | Yes, but heavy | Stable runtime; Apache 2.0 licence | Medium |
| Fine-tuned Qwen2.5-0.5B via llama.cpp (Spends app) | Specialist SMS-to-JSON model | 352 MB at 4-bit; under 1 GB RAM while running | About 1.5 s per SMS on a Pixel 7a | Yes, but background jobs die at 10 minutes | Self-maintained native bridge | Hard (JNI, native builds) |
| ONNX Runtime / ExecuTorch / MLC LLM | Alternative runtimes | Varies | Not benchmarked in this research | Yes | Mature but extra glue code | Medium–hard |

**Picks**

1. **Categorisation:** no LLM. Rules + merchant dictionary + correction memory, then pure-Kotlin fuzzy matching and a tiny n-gram classifier. Add EmbeddingGemma 2 (165 MB) through LiteRT-LM in Release 2 only if your evaluation shows the cheap layers miss too much. Avoid the ML Kit Embeddings API for now because it is Preview, needs Developer Preview enrolment, and Google’s terms bar Preview services from production use.
2. **Fallback SMS parsing:** Gemini Nano through the ML Kit Prompt API with `@Generable` structured output, run only when you open the unknown-messages screen (it is foreground-only anyway). If it disappoints, move to a small fine-tuned model under LiteRT-LM. Either way, results are drafts that pass deterministic checks and go to the review inbox.
3. **Plain-language summaries:** templates over computed numbers. If you want nicer wording later, have Gemini Nano rephrase a sentence that already contains every number, and reject any output whose numbers differ from the input.

## Key Findings

### 1a. Transaction categorisation: what actually works

- **Your own history beats a bigger model for repeat merchants.** In Intuit’s QuickBooks paper (arXiv 2506.09234, June 2025), a top-K nearest-neighbour lookup over transaction-text embeddings reached 65.80% top-1 accuracy on its own, and the authors note it is “highly effective for repeated transactions”. Their best combined system reached 68.67% top-1 and 88.04% top-5. ([arxiv](https://arxiv.org/pdf/2506.09234)) These are hard business-accounting categories, so personal categories like food and fuel should score higher, but the lesson is that memory of past choices is the core.
- **Confidence gating is where accuracy comes from.** An SME bank-transaction study (arXiv 2508.05425, August 2025) scored 73.49% overall but 90.36% on predictions with confidence of at least 0.8. ([arxiv](https://arxiv.org/html/2508.05425v1)) That is exactly the review-inbox design: auto-accept only confident guesses, queue the rest.
- **General LLMs are mediocre on long-tail merchants without merchant knowledge.** Ntropy’s public benchmark repository on hard, long-tail transactions scored GPT-4 at 0.71 labelling accuracy, a fine-tuned Llama 13B at 0.78 and Ntropy’s own API at 0.86. ([github](https://github.com/ntropy-network/enrichment_models)) Ntropy’s marketing elsewhere claims 95%+; treat vendor claims as vendor claims, but the ranking (specialised data and merchant databases beat a raw prompt) is consistent. ([linkedin](https://www.linkedin.com/company/ntropy))
- **Weak supervision plus fastText embeddings works for classical ML.** A 2023 paper (arXiv 2305.18430) combining heuristics with transaction-trained fastText embeddings reported 90% average balanced accuracy, which is the kind of result a pure-Kotlin n-gram classifier can approach on a single user’s data. ([researchgate](https://www.researchgate.net/publication/371163560_Scalable_and_Weakly_Supervised_Bank_Transaction_Classification))
- **Real open-source apps use LLMs as a suggester, not an oracle.** The maintained Firefly III AI categoriser fork first checks recent categorised transactions as few-shot examples (“History match? → CLASSIFIED, skip everything else”), optionally runs a cheap pre-classifier with a 0.85 auto-accept threshold, and only then calls an LLM that may answer CLASSIFIED, ASSUMED or NEEDS_REVIEW. ([github](https://github.com/ejagombar/FireflyIII-AI-Categorizer)) ([github](https://github.com/asaez85/FireflyIII-AI-Categorizer)) Copy that shape.

**UPI person-to-person payments.** When the payee is a person’s name or a personal VPA (for example `name@okhdfcbank`), no model can know whether it was dinner split with a friend or rent. Put these in a “Person” pseudo-category by default, remember your choice per VPA (a friend’s VPA usually stays “Food/Eating out” or “Shared”, your landlord’s stays “Rent”), and ask once in the review inbox. Detect them deterministically: the payee string has no merchant markers and the VPA handle is a personal one rather than a merchant QR pattern (paytmqr…, BharatPe, PhonePe merchant IDs).

**Unknown small merchants.** Small QR merchants (“SRI LAKSHMI STORES”) are guessable from words (“stores”, “hotel”, “medicals”, “petrol”, “bakery”) by a keyword list or the n-gram classifier, with a low-confidence label that you confirm once; after that the VPA is remembered forever.

### 1b. Merchant name cleaning and entity resolution

This is mostly deterministic text work, and it is where the biggest accuracy gains are cheaply available:

- Upper-case, strip payment-processor prefixes (`PAY*`, `RAZ*`, `UPI-`, `POS`), trailing city names, `LTD`/`PVT`, reference numbers and digits.
- For VPAs, split on `@`: the handle (`@paytm`, `@ybl`, `@okhdfcbank`, `@axisbank`) tells you the app/bank, and the left part often contains the merchant (`swiggy.in@axisbank`) or a QR merchant ID.
- Keep an alias table (`raw_key → clean_merchant`), filled by you once per new merchant; fuzzy matching (token-set similarity) proposes merges such as “ZOMATO LTD GURGAON” ↔ “ZOMATO”.
- Indian-language names: keep the raw string, and let the alias table map it; an embedding model trained on 100+ languages (EmbeddingGemma is) helps only if you later need similarity across scripts.

### 1c. SMS understanding with AI

- **Transactional / promotional / OTP classification is a solved problem with small ML or rules.** According to Microsoft Stories India, SMS Organizer was “Launched in March 2017 and available only in India for Android devices” and “uses sophisticated on-device machine learning models to sort through messages, classifying them as personal, transactional and promotional”, entirely offline, on the smartphone itself. For you, the known-sender allow-list plus keywords (OTP, “do not share”, offer, “pre-approved”) is enough; there is no need for a model here.
- **LLM fallback parsing works, but only fine-tuned or carefully validated.** The strongest real-world evidence is the Spends app write-up by Abdus Azad (November 1, 2026), built on 41,706 labelled Indian SMS:
  - Hand-written regex: 93.5% “every field right”.
  - Classic ML: 99.3% on seen formats, but it fell to 81% for the 2026 test year after one bank changed one template.
  - Untuned Qwen2.5-0.5B with the full guideline in the prompt: 8.1%.
  - The same model fine-tuned with LoRA: 99.0% every-field-right and 99.9% on amounts, including all 496 messages of the new template.
  - It runs at about 1.5 s per SMS on a Pixel 7a, 352 MB at 4-bit, and the app accepts the model’s answer only if “the JSON is valid and the amount literally appears in the SMS”. ([abdus](https://abdus.net/posts/from-regex-to-a-small-language-model))
- **Untuned small models invent transactions.** The FinnAI model card (a Qwen3-1.7B fine-tune) warns that “raw Qwen3 almost always invents a transaction on OTP/promo SMS”. ([huggingface](https://huggingface.co/finndot/finnai-slm-v3-litertlm)) A hackathon fine-tune of Tiny Aya (3.35B) showed the few-shot baseline filling amount, merchant and account for a non-transaction, while the fine-tuned model’s hallucination rate on unseen formats was 2.0%. ([huggingface](https://huggingface.co/Meowniece/tiny-aya-sms-extract-writeup)) ([github](https://github.com/Anshul-Amin/tiny-aya-sms-extract))
- **Generating regex templates from the unknown queue** is best done at development time: paste a redacted sample into a capable model on your laptop, ask for a Kotlin regex plus three unit tests, and commit only what passes your parser tests. Never let a model write and deploy a template on the phone.

### 1d. Self-transfers, card bill payments, refunds, duplicates

Rules beat ML here because you know your own accounts. A self-transfer is a debit on one of your accounts and a credit on another of yours with the same amount within a short window (or a payee matching your own name/VPA). A card bill payment is a debit whose payee matches one of your three card issuers plus the card’s last 4 digits. A refund is a credit whose clean merchant matches an earlier debit with an equal or smaller amount. Duplicates are same reference number, or same amount + merchant + account within minutes. The Spends author found even a fine-tuned model “memorised my name” for transfer detection until he added the owner explicitly to every prompt, which is a good reminder that “is this my own money?” belongs in deterministic code. ([abdus](https://abdus.net/posts/from-regex-to-a-small-language-model))

### 1e. Recurring payments and subscriptions

PennyWise advertises “automatic subscription detection” and does it with app logic, not its LLM. ([google](https://play.google.com/store/apps/details?id=com.pennywiseai.tracker&hl=en_US)) The robust method: group by clean merchant, require at least three occurrences, check that the gaps cluster around 7, 30 or 365 days (median gap with a tolerance of a few days) and that amounts are stable (within about 10%, or exact for SIPs and EMIs). Predict the next date as last date + median gap. A price increase is the latest amount above the previous stable amount. This is statistics, effort is a weekend, and it is fully explainable (“charged on the 5th, four months in a row”).

### 1f. Anomaly detection

Use three cheap detectors: (1) fee and charge keywords (late fee, finance charge, forex markup, cross-currency, GST on fees, annual fee, SMS alert charges) as rules; (2) duplicate charges as above; (3) “unusually large” as a robust z-score using the median and median absolute deviation of that category over the last 90 days. With 3–4 months of data, anything fancier (isolation forests, autoencoders) has too little history to beat these and cannot explain itself.

### 1g. Forecasting the spendline

With 3–4 months of history, a machine-learning forecaster is not statistically justified: you have three or four month-end points. Use a pace projection: month-end estimate = spend so far ÷ (last month’s cumulative share at the same day) and blend it with “spend so far + remaining known recurring bills + average daily discretionary spend × days left”. Show it as a range (for example the spread of the last three months’ pace) rather than a single number, and label it “projection”. Revisit only after 12+ months of data.

### 1h. Insight generation

Compute the facts first (category deltas month-on-month, top three merchants driving the change, biggest days, weekday pattern) and fill sentence templates. This is what a “why is this month higher” explanation should be: a ranked list of contributions, which a template renders perfectly. A small LLM adds only fluency, and the ML Kit Summarization API is designed for articles and chats, not number-dense ledgers. If you try Gemini Nano for wording, pass it a finished sentence with numbers and reject any output whose numbers do not match.

### 1i. Semantic search

Not needed in Release 1–2. Your transactions are short merchant strings with structured fields; filters (category, merchant, amount range, date, account) plus a plain text search cover nearly every question. Semantic search is attractive mainly when paired with a chat assistant, which you have ruled out. Google’s ML Kit Embeddings API plus AndroidX AppSearch makes it easy later, but it is Preview today.

### 1j. Document AI

Order of preference: CSV import (deterministic), then text-based PDF statements via a PDF text extractor with per-bank column rules, then ML Kit text recognition for photos or scanned receipts. PennyWise sells PDF statement import as a Pro feature, which suggests it is valuable but laborious. CAS mutual-fund statements and password-protected PDFs are deterministic parsing problems; an LLM would add hallucination risk to numbers. Keep this in “Later”.

### 1k. Auto-tagging and grouping

Trips: a cluster of spends in travel, hotel and fuel categories plus out-of-city merchant descriptors within a few days; propose “Trip?” and let you name it. Reimbursable/work: a rule per merchant or a manual tag that the correction memory then repeats. Shared expenses: flag P2P credits that follow a food or travel debit within a few days. All rule-based, all explainable.

### 1l. Limits and budget suggestions (Control)

Suggest each category cap as the median of the last 3–4 months, rounded, and show the highest and lowest month beside it. Safe-to-spend = income expected − known recurring bills − goal contributions − spend so far. No ML needed.

### 1m. Developer-side leverage (the best use of LLMs for you)

- Generate parser unit-test fixtures and synthetic SMS variants for each of your six issuers (with fake amounts and last-4 digits).
- Draft regexes from the unknown queue (redacted).
- Build a seed merchant dictionary for Indian merchants. Two public starting points: the Karthik-Eswar “indian-transaction-categorization-synthetic” dataset on Hugging Face (970 MIT-licensed rows, 21 categories, real Indian narration shapes such as `UPI-PharmEasy-vikas.395@paytm-SBI-...`), and the much larger mitulshah “transaction-categorization” set (4.5 million synthetic rows across five countries including India). ([huggingface](https://huggingface.co/datasets/Karthik-Eswar/indian-transaction-categorization-synthetic)) Kaggle UPI datasets exist but are synthetic and mostly built for fraud or status prediction, not categorisation. ([github + 2](https://github.com/Aryan-Chandra9/UPI_TRANSACTION_AI))
- Write the evaluation harness (see below) as a plain JVM test in your parser module.

### Real-world evidence: PennyWise and others

- **PennyWise (AGPL-3.0, 558 GitHub stars):** all SMS parsing is done by a pure-Kotlin `parser-core` module covering 157–172 banks depending on the build; the LLM is not used for parsing. The README says AI runs on “Google AI Edge LiteRT-LM running Qwen 2.5”, downloaded as “a one-time ~1.5 GB download from Cloudflare R2, only if you open the AI chat and choose to download it”. ([github](https://github.com/sarim2000/pennywiseai-tracker)) ([github](https://github.com/sarim2000/pennywiseai-tracker/blob/main/README.md)) The model powers only the chat assistant (“What did I spend on food?”). An earlier version used MediaPipe for on-device AI (IzzyOnDroid submission). ([gitlab](https://gitlab.com/IzzyOnDroid/repo/-/issues/821)) The Play Store rating is 3.6 from 170 reviews, and one Indian reviewer wrote: “The AI idea is good, but it is not working, it says transactions updated but actually not.” ([google](https://play.google.com/store/apps/details?id=com.pennywiseai.tracker&hl=en_US)) I found no published battery measurements.
- **Spends (beta, Nov 2026):** the most rigorous public comparison of regex, classic ML and a fine-tuned small model on Indian bank SMS, summarised in 1c. Two practical warnings from it: “A whole inbox takes hours” at 1.5 s per message, and “Play Protect says no. In India it blocks sideloaded apps that read SMS, with no override”, so the author installs over USB. ([abdus](https://abdus.net/posts/from-regex-to-a-small-language-model))
- **Microsoft SMS Organizer:** on-device ML classification of personal / transactional / promotional SMS since its March 2017 India launch, “entirely offline, on the smartphone itself” (Microsoft Stories India).
- **Ntropy:** commercial enrichment; its own benchmark shows merchant databases plus fine-tuned models beat a raw GPT-4 prompt. ([github](https://github.com/ntropy-network/enrichment_models))
- **Not verified in this research:** engineering details of Fold, Axio, CRED, Jupiter, INDmoney, Copilot Money, Monarch Money, YNAB, Rocket Money, Plaid Enrich, Truecaller and the Monzo/Revolut/Nubank blogs. I could not confirm current, primary-source descriptions of their categorisation methods or accuracy, so they are not used as evidence here.

### 2. The on-device stack, verified against official docs (as of November 2026)

**Gemini Nano via ML Kit GenAI (AICore)**

- Device support: Google’s ML Kit GenAI overview (last updated November 10, 2026) lists the Galaxy S25 Ultra under **Gemini Nano 4** for direct model access (Prompt API) and agents, and in the device list for Summarization, Proofreading, Rewriting and Image Description. Model version can vary with RAM, OS version and AICore updates; check at runtime with `getBaseModelName()`. ([google](https://developers.google.com/ml-kit/genai))
- Versions: `genai-prompt` 1.0.0-beta5 and `genai-embedding` 1.0.0-alpha1 (release notes, October 26, 2026). ([google](https://developers.google.com/ml-kit/release-notes)) Direct model access is Beta: “not subject to any SLA or deprecation policy” and changes “may... break backward compatibility”. ([google](https://developers.google.com/ml-kit/genai/prompt/android?hl=es-419))
- Limits: input “under 4000 tokens, or approximately 3000 English words”; long outputs (more than 4K tokens) should be avoided (get-started page, last updated October 27, 2026). ([google](https://developers.google.com/ml-kit/genai/prompt/android/get-started))
- Structured output: Alpha, Kotlin-only, via `@Generable`/`@Guide` annotations with a KSP compiler (KSP 2.3.6+, Kotlin 2.3+), supporting strings with enum values, numbers with min/max, booleans, lists and nested classes; finish reasons include `PARSE_CLASS_ERROR` and `STRUCTURE_VALUES_INVALID`. Check `isStructuredOutputFeatureAvailable()` first, add ProGuard keep rules, and count tokens including the schema. ([google](https://developers.google.com/ml-kit/genai/prompt/android/structured-output)) ([google](https://developers.google.com/ml-kit/release-notes)) Enum-constrained categories are a good fit.
- Restrictions: inference only when your app is the top foreground app; a foreground service gets `BACKGROUND_USE_BLOCKED`. A per-app quota returns `BUSY` for bursts and `PER_APP_BATTERY_USE_QUOTA_EXCEEDED` for long-term overuse. “This API is not supported on devices with an unlocked bootloader.” ([google](https://developers.google.com/ml-kit/genai)) ([google](https://developers.google.com/ml-kit/genai/prompt/android/get-started))
- Sideloading: no official page says Play installation is required; installing from Android Studio appears fine, but I could not confirm it in the docs. A known issue is error 601-BINDING_FAILURE right after device setup or if AICore is reinstalled; the fix is to update AICore and reinstall the app. ([google](https://developers.google.com/ml-kit/genai/prompt/android/get-started))
- Languages: no official per-language list for the Prompt API was found; Google says language support varies by device configuration.
- Terms (ML Kit GenAI API Additional Terms, last modified May 14, 2025): you must be 18+, may use the APIs in production, “may not use any Services identified as ‘Preview’... for production use”, and must follow the Generative AI Prohibited Use Policy. ([google](https://developers.google.com/ml-kit/genai-terms))

**ML Kit GenAI Embeddings API** (page last updated November 12, 2026): uses EmbeddingGemma 2 managed by AICore, 768-dimension vectors (shortenable via Matryoshka), 256-token input, pairs with AndroidX AppSearch semantic search. It is Preview and requires the phone’s Google account to be enrolled in the AICore Developer Preview programme. Its best-practices section recommends WorkManager indexing while charging and idle, ([google](https://developers.google.com/ml-kit/genai/embedding/android?hl=de)) which conflicts with the general foreground-only rule; test before relying on it.

**Google AI Edge LiteRT-LM** (overview fetched November 2026): Kotlin API marked “Stable”, CPU/GPU/NPU on Android, function calling with constrained decoding, supports Gemma, EmbeddingGemma 2, Llama, Phi-4 and Qwen. Published numbers: Gemma 4 E2B is 2,583 MB with 47 tok/s CPU and 52 tok/s GPU decode on an S26 Ultra; Gemma 3 1B is 1,005 MB with 33 tok/s CPU decode on an S24 Ultra; EmbeddingGemma 2 text is 165 MB at about 27 ms per text on an S26 Ultra. S25 Ultra (Snapdragon 8 Elite) numbers should land between the S24 and S26 Ultra figures; Google’s Qualcomm NPU accelerator for LiteRT was demonstrated on an S25 Ultra but needs ahead-of-time compiled models.

**Models and licences**

- Gemma 4 (released April 2, 2026: E2B, E4B, 26B MoE, 31B) is Apache 2.0, the first Gemma under a standard open-source licence. ([Wikipedia](https://en.wikipedia.org/wiki/Gemma_(language_model))) ([the-decoder](https://the-decoder.com/googles-gemma-4-is-now-available-with-apache-2-0-licensing-for-the-first-time/))
- Gemma 3 and earlier, including FunctionGemma and the original EmbeddingGemma (308M parameters, under 200 MB RAM quantised, September 2025), ([googleblog](https://developers.googleblog.com/en/introducing-embeddinggemma/)) ([gigazine](https://gigazine.net/gsc_news/en/20250905-google-embeddinggemma/)) were released under the Gemma Terms of Use; check the licence of any specific checkpoint, including EmbeddingGemma 2, before shipping. ([huggingface](https://huggingface.co/kartikaybagla/functiongemma-bank-sms-parser))
- Qwen2.5-0.5B-Instruct is Apache 2.0 (per the Spends write-up). ([abdus](https://abdus.net/posts/from-regex-to-a-small-language-model))

**Classical ML on Android:** for a single user with a few hundred labelled merchants, a pure-Kotlin multinomial naive Bayes or logistic regression over character 3–5-grams is a few hundred lines, retrains on-device in well under a second, and is easy to explain. MediaPipe Text Classifier with Model Maker or a scikit-learn model exported to ONNX or LiteRT also works, but adds a Python training loop and model-file shipping for little gain at your data size. I did not benchmark these directly in this research.

### 3. Cloud AI as an opt-in extra

- **Cost (my calculation from published list prices; assumes ₹88 per US$, about 400 input and 20 output tokens per merchant, no batching):**
  - Gemini 2.5 Flash-Lite at US$0.10 / US$0.40 per million input/output tokens (Google Developers Blog: “our fastest and lowest cost ($0.10 input per 1M, $0.40 output per 1M) model”): about US$0.048, roughly **₹4 per 1,000 merchants**, halved on the Batch tier (US$0.05 / US$0.20 per Google’s Gemini API pricing page).
  - Claude Haiku 4.5 at US$1 / US$5 per million (Anthropic: “Pricing is now $1/$5 per million input and output tokens”): about US$0.50, roughly **₹44 per 1,000**.
  - Sending 50 merchants per request cuts the instruction overhead several-fold. OpenAI’s small models were not price-checked in this research.
- **What leaves the phone:** only the cleaned merchant string and your category list. Never amounts, dates, account numbers, last-4 digits, balances, VPAs of people, or raw SMS. Send only merchants that failed every on-device layer.
- **Retention terms:**
  - Gemini API unpaid tier: Google “uses the content you submit... to provide, improve, and develop Google products”, with possible human review, and tells developers not to submit personal information. Use paid billing only.
  - Gemini API paid tier: prompts are not used to improve products, but Google’s own Gemini API abuse-monitoring page says it retains prompts and outputs “for fifty-five (55) days for the purposes of detecting and preventing violations of the Prohibited Use Policy”.
  - Anthropic’s terms were not re-verified here.
- **Verdict:** not worth it for Release 1. Your merchant set is small and repetitive; after a month of corrections, the on-device memory will cover most spends. A one-time, manual, redacted bootstrap (your top 300 merchant strings sent from your laptop, not the app) captures most of the cloud benefit without adding network code to the app.

### 4. Accuracy and evaluation

Published results are not comparable to yours (different categories, countries, merchants), so measure on your own data:

1. **Build the gold set.** Export 300–500 of your parsed transactions (merchant string, kind, your true category), stratified across all six accounts and UPI. Label them yourself; it takes about two hours.
2. **Split by date, not randomly.** Train or fill memory on older months and test on the newest month. The Spends author stresses this because banks reuse templates and random splits “flatter everything”. ([abdus](https://abdus.net/posts/from-regex-to-a-small-language-model))
3. **Metrics.** Coverage (share auto-labelled above threshold), precision of auto-labels, and review-inbox load per week. Target: auto-labels above 95% correct, and fewer than about 10 review items a week after the first month.
4. **Ablate layer by layer.** Rules only → plus dictionary → plus correction memory → plus fuzzy → plus n-gram classifier → plus embeddings → plus LLM. Adopt a layer only if it raises coverage without lowering precision.
5. **For parsing,** score “every field right” per SMS and amount accuracy separately, and keep a frozen set of real SMS per issuer as regression fixtures; rerun it on every parser change.

## Proposed categorisation pipeline

**Step 0 — Kind first (deterministic).** Classify kind (spend, income, self-transfer, card bill, refund, fee, investment, cash) with rules. Only spends and refunds go to categorisation.

**Step 1 — Normalise.** Build a `merchantKey` from the cleaned string or VPA (see 1b).

**Step 2 — Layered lookup, stop at first confident hit:**

| Layer | Source | Confidence | Action |
| --- | --- | --- | --- |
| L1 User rule | Rules you wrote (“contains IRCTC → Travel”) | 1.00 | Auto-accept |
| L2 Correction memory | Exact `merchantKey` or VPA you labelled before | 0.98 (lower if you have labelled the same key two different ways) | Auto-accept; if your past labels conflict, review |
| L3 Seed dictionary | Bundled Indian merchant → category table | 0.90 | Auto-accept, shown with a “dictionary” badge |
| L4 Fuzzy match | Similarity ≥ 0.92 to a known merchant | Similarity score | ≥ 0.92 auto-accept; 0.80–0.92 review with suggestion |
| L5 Learned model | n-gram naive Bayes/logistic regression, later embedding nearest-neighbour (top-k vote of your labelled merchants) | Calibrated probability / vote share | ≥ 0.85 auto-accept; 0.5–0.85 review with suggestion; below 0.5 review blank |
| L6 Optional LLM | Gemini Nano with an enum-constrained `@Generable` category, run in a foreground batch when you open the review inbox | Never auto-accepted | Always review, as a suggestion |
| P2P | Personal VPA / person name | — | “Person” default; review once per VPA |

**Learning from corrections.** Every review-inbox decision writes `(merchantKey → category, timestamp, source=user)` to the memory table, retrains the n-gram model (seconds) and, if embeddings are on, stores that merchant’s vector. Offer “apply to all past transactions from this merchant” with one tap. A later correction overrides earlier ones (latest wins), so the system follows changing habits.

**Explaining “why this category”.** Store the deciding layer and evidence on each transaction and show it in plain words: “Your rule: contains SWIGGY”, “You labelled this merchant on 12 Oct”, “Similar to ZOMATO (93%)”, “Model guess, 78% sure: words ‘medicals’”. This is the main reason to prefer memory and nearest-neighbour over an LLM: the explanation is true, not generated.

**The hard rule, enforced in code:**

- Amounts, dates, direction, account and reference numbers come only from the deterministic parser.
- If a model ever extracts any of these (fallback parsing), accept the result only if:
  - the amount string appears verbatim in the SMS;
  - the last 4 digits match one of your six accounts;
  - the date is within a few days of the SMS timestamp;
  - the direction keyword (debited/credited/spent/received) agrees;
  - the record lands in the review inbox, never directly in the ledger.

## Skip list (with reasons)

- **Chat assistant.** You ruled it out, and PennyWise’s own Play reviews show it can confuse users when it misreports what it did. ([google](https://play.google.com/store/apps/details?id=com.pennywiseai.tracker&hl=en_IN))
- **Semantic / natural-language search.** Filters cover the need; the Google embeddings path is Preview; it costs a model download for marginal value.
- **ML forecasting of the spendline.** Three or four data points cannot support it; a pace projection with a range is more honest.
- **LLM-written insights from raw transactions.** High hallucination risk with numbers; templates over computed facts are better and free.
- **LLM as primary parser.** Your regex templates are deterministic and testable; Spends’ regex already hit 93.5%, and untuned small models score near zero (8.1%) or invent transactions.
- **Cloud categorisation built into the app in Release 1.** It breaks the no-network principle for a gain that correction memory delivers within weeks.
- **On-device neural network training (fine-tuning on the phone).** Retraining a tiny n-gram model or updating a nearest-neighbour index gives you personalisation without the complexity.
- **Receipt OCR in early releases.** SMS already gives you the amount and merchant; receipts add line items you have not asked for.

## Caveats and risks

- **Silent drift when banks change SMS formats.** This is your largest real risk, larger than any model risk. Spends saw one template change break classic ML for a fifth of a year’s test messages. Mitigations:
  - a per-sender “parse success rate” counter and a weekly alert if any issuer drops;
  - the unknown-messages queue;
  - fixture tests per issuer;
  - monthly CSV statement reconciliation (already planned).
- **Hallucinated numbers.** Mitigated by the hard rule above. Never let model output write to amount fields.
- **Dependence on system AI.** Gemini Nano access is Beta (structured output Alpha), foreground-only, quota-limited, model versions vary by device, and an unlocked bootloader disables it. Design every AI feature so the app works fully without it.
- **Battery and storage.** Rules and n-gram models are free. EmbeddingGemma 2 adds 165 MB; Gemma 4 E2B adds 2.6 GB; PennyWise’s Qwen model is about 1.5 GB. Historic backfill with an LLM is slow (Spends: hours for 13,466 SMS at 1.5 s each), so run any LLM only on the unknown queue, never on the whole inbox. No battery measurements were found for PennyWise.
- **Licences.**
  - PennyWise is AGPL-3.0: read it for ideas, but copying its parser code into Kanakku would oblige you to release Kanakku under AGPL if you ever distribute it.
  - Gemma 4 and Qwen2.5 are Apache 2.0; Gemma 3-era models use the Gemma Terms of Use.
  - The ML Kit GenAI terms forbid Preview services in production and require users to be 18+.
- **Distribution in India.** Per the Spends author, Play Protect in India blocks sideloaded apps that read SMS with no override, so plan on installing from Android Studio/ADB for your own phone, and expect a Play SMS-permission declaration if you ever publish.
- **Fast-moving facts.** Versions, device lists and prices above were checked against pages dated October–November 2026; Gemini API prices for some models are reported to change on December 1, 2026 and January 1, 2027. ([major](https://www.major.build/blog/gemini-api-pricing)) Gemini 2.5 Flash-Lite’s US$0.10/US$0.40 list price is confirmed by the Google Developers Blog GA post, and Claude Haiku 4.5’s US$1/US$5 by Anthropic’s launch post.

## First weekend: test the most promising idea cheaply

1. **Saturday morning (2 h): build the gold set.** Dump your last three months of parsed transactions to CSV from the parser module’s tests (or a debug screen) and hand-label 300 merchant strings with your category list.
2. **Saturday afternoon (3 h): baseline in the pure-Kotlin parser module.** Implement `normaliseMerchant()`, an alias map and a correction-memory map; write a JVM test that replays the gold set chronologically (memory learns from each label after predicting it) and prints coverage and precision. This single number tells you how far “just remember” gets you, likely the majority of spends.
3. **Sunday morning (2 h): add fuzzy matching and a tiny n-gram naive Bayes** in the same test harness; record the gain per layer.
4. **Sunday afternoon (2 h): one Gemini Nano experiment on the S25 Ultra.** Use the ML Kit Prompt API sample to categorise the 50 merchants your baseline missed, using an enum-constrained category list, and to parse 10 SMS from your unknown queue. Score them against your labels, and check each extracted amount appears verbatim in its SMS. If Nano adds less than a few points of coverage at high precision, park it and ship the rules-plus-memory pipeline in Release 1.

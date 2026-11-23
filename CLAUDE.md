# Kanakku

Private, on-device Android app that turns bank and card SMS into one ledger.
One user (the developer), one phone (Samsung Galaxy S25 Ultra), India.

The full plan is in `docs/PRD.md`. Read the relevant section before planning any feature.
The research behind it is in `docs/research/`: `on-device-ai.md` (categoriser layers, thresholds, recurring and anomaly rules) and `money-apps.md` (existing apps, plus investing and tax notes for later).

## Working with the developer

- Experienced in web development, new to Kotlin and Android. Explain Kotlin and Android ideas briefly as you use them.
- Prefer simple, readable code over clever code.
- Works on weekends. Keep changes small, and propose a plan before any large change.
- Never add Claude to commits or pull requests: no `Co-Authored-By` line and no "Generated with Claude" line.

## Stack

- Kotlin, Jetpack Compose, Material 3, single activity
- Navigation 3
- ViewModel with StateFlow, data flowing one way
- Room 3 (KSP) with SQLCipher for Android as the encrypted driver
- WorkManager for parsing, catch-up scans and reminder checks
- AndroidX Biometric for the app lock
- Jetpack Glance widget (release 2)
- A hand-written dependency container first, Hilt later
- Gradle Kotlin DSL with a version catalog

## Modules

- `:app` — the Android app: screens, Room, SMS access, workers
- `:parser` — pure Kotlin/JVM with no Android imports: SMS templates, merchant cleaning and the categoriser, all unit tested

## Hard rules

1. **No network.** Release 1 makes no network calls. No analytics, no crash reporting, no dependency that phones home.
2. **Money is `Long` paise.** Never `Float` or `Double`.
3. **Numbers come from the parser.** Amounts, dates, account digits and direction come only from deterministic parsing. No model output may write these fields.
4. **Keep the evidence.** Every transaction keeps a reference to its raw SMS.
5. **Lose nothing.** An SMS no template understands goes to the unknown queue. OTP messages are never stored.
6. **Not everything is spending.** Self-transfers, card bill payments and investments are separated by `kind`, and `linked_txn_id` joins the two sides.
7. **Encrypt.** The database uses SQLCipher, with its key wrapped by an Android Keystore key. Do not use the deprecated `androidx.security:security-crypto`.
8. **No real data in Git.** Never commit real SMS, statements, account numbers or the database. Fixtures are redacted. `private/` stays in `.gitignore`.
9. **No copied AGPL code.** Do not copy from PennyWise. Reading it for ideas is fine.
10. **Migrations from day one.** Every Room schema change ships with a migration.

## Parsers

- One template set per sender, built in this order: ICICI Bank savings, ICICI credit card, SBI, Slice bank, Slice card, Jupiter Edge+ card (CSB Bank).
- Match the bank code inside the sender ID, not the whole sender string.
- Every template has fixture tests in `:parser`. A parser change must keep every fixture passing.
- Each parser carries a version, so old messages can be parsed again.

## Categorisation layers

User rules → correction memory (exact merchant key or UPI ID) → merchant dictionary → fuzzy match (0.92 or more) → small learned model (0.85 or more) → otherwise the review inbox.

Store the deciding layer on each transaction, so the app can show why a category was chosen.

## Current phase

Phase 1, "See", aimed at mid-January 2027: project skeleton, SMS inbox read, `:parser` with fixtures, ledger, transfer detection, categories from rules and memory, review inbox, first spendline, lock and export.

The order of work and the gate for each phase are in the PRD section "Build plan and milestones".

## Commands

Run these from the project root. Set `JAVA_HOME` to the Temurin 21 JDK in `%USERPROFILE%\.jdks\temurin-21.0.13.1` first. The Android SDK path lives in `local.properties`, which is not committed.

- Build: `.\gradlew.bat :app:assembleDebug`
- Parser tests: `.\gradlew.bat :parser:test`. It runs every test twice: normally, then with Unicode regex rules close to the phone's (`androidLikeTest`; close, not equal, so new patterns follow the rules in `ParserRegex.kt`). When `private/corpus/bank-sms.jsonl` exists, both runs also parse the real messages and fail on any value they cannot find in its SMS. They write their reports to `private/reports/` (`parser-coverage*.md`, `parser-outcomes*.txt`), and the second run fails if it reads any real message differently from the first.
- Rebuild that corpus from an SMS Backup & Restore file: `python -I -X utf8 tools/extract_bank_corpus.py <backup.xml> private/corpus/bank-sms.jsonl`. When `Banks.kt` learns a new sender code, add it to the script's list too.
- Install on the phone over USB: `.\gradlew.bat :app:installDebug`
- Before every commit: `python -I -X utf8 tools/leak_check.py`. It fails if a real value from `private/corpus/bank-sms.jsonl` (account digits, UPI IDs, payee names, numbers of 6 or more digits) is in any file Git would commit. It cannot see amounts, dates, short numbers or counts written in prose, so fixtures and comments must be invented anyway.
- Run one Gradle build at a time. This PC has little free memory.

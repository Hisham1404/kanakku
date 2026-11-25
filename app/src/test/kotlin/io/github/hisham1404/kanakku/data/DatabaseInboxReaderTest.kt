package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.ParseStatus
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.OtpDetector
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.ui.model.AccountKind
import io.github.hisham1404.kanakku.ui.model.FoundAccount
import io.github.hisham1404.kanakku.ui.model.ScanState
import io.github.hisham1404.kanakku.ui.model.ScanStatus
import io.github.hisham1404.kanakku.ui.model.TemplateVersion
import io.github.hisham1404.kanakku.work.FirstScanProgress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

/** The first read of the inbox, as onboarding and Settings see it (decisions 14, 26 and 43). */
@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseInboxReaderTest {
    private val ledger = FakeLedger { 0L }
    private val accountRepository = AccountRepository(ledger.accounts, FakeCardCycleDao(), ledger.settings, now = { 0L })
    private val rawMessages = FakeRawMessageDao()
    private val progress = MutableStateFlow<FirstScanProgress>(FirstScanProgress.NotStarted)

    private fun TestScope.reader(versions: Map<String, Int> = SmsParser().versions()) = DatabaseInboxReader(
        startFirstScan = {},
        firstScanProgress = { progress },
        settings = { ledger.settings },
        accounts = { accountRepository },
        messages = { RawMessageRepository(rawMessages) },
        versions = versions,
        scope = backgroundScope,
        io = UnconfinedTestDispatcher(testScheduler),
    )

    private fun account(id: Long, type: AccountType, bank: Bank?, digits: String?, name: String, archived: Boolean = false) =
        AccountEntity(id = id, name = name, type = type, bank = bank, digits = digits, archived = archived, createdAt = 0)

    @Test
    fun `a finished scan reads as still reading until the accounts it found are made`() {
        assertEquals(ScanState(), scanState(FirstScanProgress.NotStarted, accountsMade = false, accounts = 0, transactions = 0))
        assertEquals(
            ScanState(ScanStatus.Reading, messagesRead = 40, messagesTotal = 100, accountsFound = 0, transactionsFound = 3),
            scanState(FirstScanProgress.Reading(40, 100), accountsMade = false, accounts = 0, transactions = 3),
        )
        assertEquals(ScanStatus.Reading, scanState(FirstScanProgress.Done, accountsMade = false, accounts = 0, transactions = 12).status)
        assertEquals(
            ScanState(ScanStatus.Done, accountsFound = 2, transactionsFound = 12),
            scanState(FirstScanProgress.Done, accountsMade = true, accounts = 2, transactions = 12),
        )
        assertEquals(ScanStatus.Stopped, scanState(FirstScanProgress.Failed(permissionMissing = true), accountsMade = false, accounts = 0, transactions = 0).status)
    }

    @Test
    fun `a scan that read the inbox but stopped before making the accounts offers Try again`() {
        // The accounts could not be saved: step 2 shows Try again and Skip, never Reading for good.
        assertEquals(ScanStatus.Stopped, scanState(FirstScanProgress.DoneButStopped, accountsMade = false, accounts = 0, transactions = 12).status)
        // A later catch-up made them: the read is done.
        assertEquals(
            ScanState(ScanStatus.Done, accountsFound = 2, transactionsFound = 12),
            scanState(FirstScanProgress.DoneButStopped, accountsMade = true, accounts = 2, transactions = 12),
        )
    }

    @Test
    fun `the scan says done with your accounts and the transactions read once the found accounts are saved`() = runTest {
        progress.value = FirstScanProgress.Done
        assertEquals(ScanStatus.Reading, reader().scan.first { it.status != ScanStatus.NotStarted }.status)

        ledger.settingsDao.values[FoundAccounts.KEY_CREATED] = "1"
        ledger.accounts.accounts += listOf(
            account(1, AccountType.BANK_ACCOUNT, Bank.ICICI, "512", "ICICI Bank account"),
            account(2, AccountType.CASH, null, null, "Cash"),
            account(3, AccountType.CREDIT_CARD, Bank.ICICI, "4001", "ICICI Bank card"),
            account(4, AccountType.BANK_ACCOUNT, Bank.SBI, "777", "SBI account", archived = true),
        )
        for (id in 1L..3L) {
            rawMessages.rows += RawMessageEntity(
                id = id, sender = "AX-ICICIT-S", body = "Made-up message $id", receivedAt = id, sentAt = null, subId = null,
                source = MessageSource.INBOX_SCAN, dedupeKey = "key-$id", parseStatus = ParseStatus.TRANSACTION,
            )
        }
        assertEquals(
            ScanState(ScanStatus.Done, accountsFound = 2, transactionsFound = 3),
            reader().scan.first { it.status != ScanStatus.NotStarted },
        )
    }

    @Test
    fun `the found accounts are yours without cash, and naming them saves with one rebuild`() = runTest {
        ledger.accounts.accounts += listOf(
            account(1, AccountType.BANK_ACCOUNT, Bank.ICICI, "512", "ICICI Bank account"),
            account(2, AccountType.CASH, null, null, "Cash"),
            account(3, AccountType.CREDIT_CARD, Bank.ICICI, "4001", "ICICI Bank card"),
        )
        assertEquals(
            listOf(
                FoundAccount(1, AccountKind.Bank, "ICICI Bank ••512", "ICICI Bank account"),
                FoundAccount(3, AccountKind.Card, "ICICI Bank ••4001", "ICICI Bank card"),
            ),
            reader().foundAccounts.first(),
        )

        reader().nameAccounts(mapOf(1L to " Salary ", 3L to " "))
        assertEquals(listOf("Salary", "Cash", "ICICI Bank card"), ledger.accounts.accounts.map { it.name })
        assertEquals(1, ledger.rebuildsQueued)
    }

    @Test
    fun `the templates are the parser's sets without the OTP detector`() = runTest {
        val templates = reader(versions = mapOf("sbi" to 3, OtpDetector.VERSION_KEY to 2, "icici-bank" to 5)).templates.first()
        assertEquals(listOf(TemplateVersion("icici-bank", 5), TemplateVersion("sbi", 3)), templates)

        val real = reader().templates.first()
        assertEquals(SmsParser().versions().size - 1, real.size)
    }
}

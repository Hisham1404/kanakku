package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.AccountEntity
import io.github.hisham1404.kanakku.data.db.MerchantMemoryEntity
import io.github.hisham1404.kanakku.data.db.MessageSource
import io.github.hisham1404.kanakku.data.db.RawMessageEntity
import io.github.hisham1404.kanakku.data.db.RuleEntity
import io.github.hisham1404.kanakku.data.db.TransactionEntity
import io.github.hisham1404.kanakku.data.db.byHand
import io.github.hisham1404.kanakku.data.db.toLedgerRow
import io.github.hisham1404.kanakku.parser.Bank
import io.github.hisham1404.kanakku.parser.BankMessage
import io.github.hisham1404.kanakku.parser.Direction
import io.github.hisham1404.kanakku.parser.NoticeType
import io.github.hisham1404.kanakku.parser.SmsParser
import io.github.hisham1404.kanakku.parser.Template
import io.github.hisham1404.kanakku.parser.TemplateSet
import io.github.hisham1404.kanakku.parser.categories.Categories
import io.github.hisham1404.kanakku.parser.categories.MemoryKeyType
import io.github.hisham1404.kanakku.parser.ledger.AccountType
import io.github.hisham1404.kanakku.parser.ledger.ByHand
import io.github.hisham1404.kanakku.parser.ledger.Kind
import io.github.hisham1404.kanakku.parser.ledger.PairStrength
import io.github.hisham1404.kanakku.parser.ledger.PairType
import io.github.hisham1404.kanakku.parser.ledger.counts
import io.github.hisham1404.kanakku.parser.templates.TemplateSets
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Decision 37: a hand edit and the rebuild it queues agree. Every kind of hand edit, on every row
 * role, leaves the same rows counting and the same settings on every row right after the edit
 * and after the rebuild. The ledger is built from made-up messages in the shapes of the parser's
 * fixtures, on the in-memory DAOs in Fakes.kt.
 */
class HandEditInvariantTest {
    private val ledger = FakeLedger { 5_000L }
    private val dao = ledger.dao

    private val iciciSavings = AccountEntity(id = 1, name = "ICICI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.ICICI, digits = "512", createdAt = 0)
    private val sbiSavings = AccountEntity(id = 2, name = "SBI savings", type = AccountType.BANK_ACCOUNT, bank = Bank.SBI, digits = "4001", createdAt = 0)
    private val sliceSavings = AccountEntity(id = 4, name = "slice savings", type = AccountType.BANK_ACCOUNT, bank = Bank.SLICE, digits = "3321", createdAt = 0)
    private val sliceCard = AccountEntity(id = 5, name = "slice card", type = AccountType.CREDIT_CARD, bank = Bank.SLICE, digits = "4417", createdAt = 0)
    private val cash = AccountEntity(id = 6, name = "Cash", type = AccountType.CASH, bank = null, digits = null, createdAt = 0)

    // Made-up messages, one per role, by message id.

    /** ₹1,240 from ICICI savings to Rohan Mehra, yourself here: one side of a strong pair. */
    private val toRohan = message(1, "AX-ICICIT-S", "10:15",
        "ICICI Bank Acct XX512 debited for Rs 1,240.00 on 21-Nov-26; ROHAN MEHRA credited. UPI:604512398765. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.")

    /** ₹1,240 into SBI savings from Rohan Mehra: the other side of the strong pair. */
    private val fromRohan = message(2, "JM-SBIINB-S", "10:20",
        "Dear Customer, Your a/c no. XXXXXXXX4001 is credited by Rs.1240.00 on 21-11-26 by a/c linked to mobile " +
            "9XXXXXX000-ROHAN MEHRA (IMPS Ref no 604512398776). -SBI")

    /** ₹2,000 out of SBI savings with no payee: one side of a weak pair, a guess from amount and time. */
    private val billFromSbi = message(3, "AX-SBIUPI-S", "11:00",
        "Rs2000.0 debited@SBI UPI frm A/cX4001 on 21Nov26 RefNo 604512398792. If not done by u, fwd this SMS to " +
            "9000000000/Call 1800000000 or 1800000000 to block UPI")

    /** ₹2,000 paid to the slice card: the other side of the weak pair. */
    private val billToCard = message(4, "VM-SLCEIT-S", "11:05",
        "Repayment of Rs.2,000 received for the slice credit card. The amount has been credited to your card account - slice")

    /** ₹99 from ICICI savings to Mango Mart, which a newer ICICI set reads as a notice: the row kept set aside. */
    private val toMangoMart = message(5, "AX-ICICIT-S", "12:30",
        "ICICI Bank Acct XX512 debited for Rs 99.00 on 21-Nov-26; MANGO MART credited. UPI:604512398781. " +
            "Call 1800000000 for dispute. SMS BLOCK 512 to 9000000000.")

    /** ₹250 from SBI savings at Riverside Cafe: the row each link edit links to. */
    private val toCafe = message(6, "VM-SBIUPI-S", "13:00",
        "Dear UPI user A/C X4001 debited by 250.0 on date 21Nov26 trf to RIVERSIDE CAFE Refno 604512398793. If not u? call 1800000000. -SBI")

    /** slice's refund sweep from the card into savings: its bank row and the card side Kanakku makes. */
    private val sweep = message(7, "AX-SLCBNK-S", "16:07",
        "Rs. 1,200 received in savings a/c xx3321 on 18-Nov-26 from credit card ending xx4417 " +
            "(Txn Ref: 3f2a9c4e-7b1d-4e8a-9c2f-5d6e7f8a9b0c) - slice", day = "2026-11-18")

    /** Two ₹450 slice card alerts for a cinema four minutes apart: the second may repeat the first. */
    private val cinema = "Your slice credit card transaction of Rs. 450 on STARLINE CINEMAS is successful. If not you, call 1800000000 - slice"
    private val cinemaFirst = message(8, "VM-SLCEIT-S", "20:00", cinema)
    private val cinemaAgain = message(9, "VM-SLCEIT-S", "20:04", cinema)

    /** SBI's two alerts for one ₹300 from Kavya Reddy: the collect alert came first, the credit alert is stored late. */
    private val collect = message(10, "VM-SBIUPI-S", "19:31",
        "Dear SBI UPI User, ur Collect Req of Rs300 to kavya.reddy@okexample (Ref No 604512398775) has been approved by Payer on 21Nov26")
    private val credit = message(11, "VM-SBIUPI-S", "19:30",
        "Dear SBI UPI User, ur A/cX4001 credited by Rs300 on 21Nov26 by (Ref no 604512398775)")

    private fun message(id: Long, sender: String, time: String, body: String, day: String = "2026-11-21") = RawMessageEntity(
        id = id,
        sender = sender,
        body = body,
        receivedAt = ZonedDateTime.parse("${day}T$time:00+05:30").toInstant().toEpochMilli(),
        sentAt = null,
        subId = null,
        source = MessageSource.LIVE,
        dedupeKey = "key-$id",
    )

    /** The ICICI savings set as it is now. */
    private val iciciBank = TemplateSets.all.single { it.id == "icici-bank" }

    /** A newer ICICI set that reads the payment to Mango Mart as a notice, and every other alert as before. */
    private val runner = run {
        val asNotice = Template("now a notice", "MANGO MART credited") { _, _ -> BankMessage.Notice(NoticeType.ACCOUNT_SERVICE) }
        val newer = object : TemplateSet("icici-bank", Bank.ICICI, iciciBank.version + 1) {
            override val templates = listOf(asNotice) + iciciBank.templates
        }
        ledger.runner(parser = SmsParser(TemplateSets.all.map { if (it.id == "icici-bank") newer else it }))
    }

    private fun rowOf(message: RawMessageEntity, derived: Boolean = false) =
        dao.transactions.single { it.rawMessageId == message.id && it.derived == derived }

    /** Everything the test changes: the tables, the settings, the rules and the correction memory. */
    private fun save() = listOf(dao.snapshot(), ledger.settingsDao.values.toMap(), ledger.rules.rules.toList(), ledger.memory.entries.toMap())

    @Suppress("UNCHECKED_CAST")
    private fun restore(saved: List<Any>) {
        dao.restore(saved[0] as List<Any>)
        ledger.settingsDao.values.clear()
        ledger.settingsDao.values.putAll(saved[1] as Map<String, String>)
        ledger.rules.rules.clear()
        ledger.rules.rules.addAll(saved[2] as List<RuleEntity>)
        ledger.memory.entries.clear()
        ledger.memory.entries.putAll(saved[3] as Map<Pair<MemoryKeyType, String>, MerchantMemoryEntity>)
    }

    /** For each row: whether it counts, and what you set on it. */
    private fun counted(): Map<Long, Pair<Boolean, ByHand>> = dao.transactions.associate { it.id to (counts(it.toLedgerRow()) to it.byHand()) }

    private suspend fun rebuild() {
        ledger.settings.markLedgerRebuildNeeded()
        assertTrue(runner.rebuildLedgerIfNeeded())
    }

    private enum class Edit { KIND, LINK, UNLINK, CATEGORY, COUNTED, NOT_COUNTED, NOTE }

    /** Makes [edit] on row [id] through the repository, as a screen would. False when the repository refuses it. */
    private suspend fun make(edit: Edit, id: Long, linkTarget: Long): Boolean {
        val repository = ledger.repository
        val row = dao.transactions.single { it.id == id }
        when (edit) {
            Edit.KIND -> repository.setKind(id, otherKind(row))
            Edit.LINK -> try {
                repository.link(id, linkTarget)
            } catch (refused: IllegalArgumentException) {
                return false
            }
            Edit.UNLINK -> repository.unlink(id)
            Edit.CATEGORY -> repository.setCategory(listOf(id), Categories.GIFTS)
            Edit.COUNTED -> repository.setCounted(id, true)
            Edit.NOT_COUNTED -> repository.setCounted(id, false)
            Edit.NOTE -> repository.setNote(id, "Checked with Meera Nair")
        }
        return true
    }

    /** A kind the row does not have, that suits its direction. */
    private fun otherKind(row: TransactionEntity): Kind = when (row.direction) {
        Direction.DEBIT -> if (row.kind == Kind.SPEND) Kind.SELF_TRANSFER else Kind.SPEND
        Direction.CREDIT -> if (row.kind == Kind.INCOME) Kind.SELF_TRANSFER else Kind.INCOME
    }

    /**
     * Makes every edit on every role in [roles], each from the state [base] saved, and returns how
     * each one that disagrees with its rebuild disagrees. Refused edits are listed in [refused].
     */
    private suspend fun tryAll(base: List<Any>, roles: Map<String, Long>, linkTarget: Long, refused: MutableList<String>): List<String> {
        val problems = mutableListOf<String>()
        for ((role, id) in roles) {
            for (edit in Edit.entries) {
                restore(base)
                if (!make(edit, id, linkTarget)) refused += "$role $edit"
                val afterEdit = counted()
                rebuild()
                val afterRebuild = counted()
                for (rowId in (afterEdit.keys + afterRebuild.keys).sorted()) {
                    if (afterEdit[rowId] != afterRebuild[rowId]) {
                        problems += "$edit on $role: row $rowId is ${afterEdit[rowId]} after the edit, ${afterRebuild[rowId]} after the rebuild"
                    }
                }
            }
        }
        return problems
    }

    @Test
    fun `every hand edit on every row role leaves the same rows counting and the same settings after the rebuild`() = runTest {
        dao.accounts += listOf(iciciSavings, sbiSavings, sliceSavings, sliceCard, cash)
        ledger.settings.setSelfNames(listOf("Rohan Mehra"))
        val first = listOf(toRohan, fromRohan, billFromSbi, billToCard, toMangoMart, toCafe, sweep, cinemaFirst, cinemaAgain)
        first.forEach(dao::add)
        // An ICICI set that reads Mango Mart as a payment, as the set of the day before did.
        ledger.runner().parse(first.map { it.id })
        ledger.repository.setCategory(listOf(rowOf(toMangoMart).id), Categories.GROCERIES)
        // Then the newer set: the payment to Mango Mart is a notice now, so its row is kept set aside.
        runner.parse(listOf(toMangoMart.id))
        rebuild()
        val cashId = ledger.repository.addCashSpend(15_000, Categories.FOOD, LocalDateTime.of(2026, 11, 21, 13, 30))
        // The collect alert, then the credit alert of a minute before it, stored late by a catch-up scan.
        dao.add(collect)
        runner.parse(listOf(collect.id))
        dao.add(credit)
        runner.parse(listOf(credit.id))
        val late = save()

        // Each role is what its name says.
        val older = rowOf(credit)
        val newer = rowOf(collect)
        assertTrue(older.excluded, "The older alert stored late is the duplicate set aside")
        assertEquals(newer.id, older.duplicateOf)
        assertEquals(true, older.duplicateSure)
        assertTrue(counts(newer.toLedgerRow()))
        val strongPair = listOf(rowOf(toRohan), rowOf(fromRohan))
        assertEquals(listOf(strongPair[1].id, strongPair[0].id), strongPair.map { it.linkedTxnId })
        assertEquals(listOf(PairStrength.STRONG, PairStrength.STRONG), strongPair.map { it.linkStrength })
        val weakPair = listOf(rowOf(billFromSbi), rowOf(billToCard))
        assertEquals(listOf(weakPair[1].id, weakPair[0].id), weakPair.map { it.linkedTxnId })
        assertEquals(listOf(PairStrength.WEAK, PairStrength.WEAK), weakPair.map { it.linkStrength })
        assertEquals(PairType.CARD_BILL, weakPair[0].linkType)
        val cardSide = rowOf(sweep, derived = true)
        assertEquals(rowOf(sweep).id, cardSide.linkedTxnId)
        val unsure = rowOf(cinemaAgain)
        assertEquals(rowOf(cinemaFirst).id, unsure.duplicateOf)
        assertEquals(false, unsure.duplicateSure)
        val keptAside = rowOf(toMangoMart)
        assertTrue(keptAside.keptAside)
        val typed = dao.transactions.single { it.id == cashId }
        assertNull(typed.rawMessageId)
        val target = rowOf(toCafe).id

        // The same ledger rebuilt once: the credit alert is the original now, as it came first. With
        // nothing set on either alert, a rebuild goes by arrival order. Nothing else changes.
        rebuild()
        val settled = save()
        val before = counted()
        rebuild()
        assertEquals(before, counted(), "The settled ledger stays as it is")
        assertFalse(rowOf(credit).excluded)

        val refused = mutableListOf<String>()
        val problems = tryAll(late, mapOf("the older alert stored late" to older.id, "the newer alert it repeats" to newer.id), target, refused) +
            tryAll(
                settled,
                mapOf(
                    "the unsure duplicate" to unsure.id,
                    "the debit of a strong pair" to strongPair[0].id,
                    "the credit of a strong pair" to strongPair[1].id,
                    "the debit of a weak pair" to weakPair[0].id,
                    "the credit of a weak pair" to weakPair[1].id,
                    "the derived card side" to cardSide.id,
                    "the row kept set aside" to keptAside.id,
                    "the cash row" to cashId,
                ),
                target,
                refused,
            )

        assertEquals(emptyList(), problems, problems.joinToString("\n"))
        // A card side Kanakku made and a row kept set aside cannot be linked by hand (decision 38).
        assertEquals(listOf("the derived card side LINK", "the row kept set aside LINK"), refused)
    }
}

package io.github.hisham1404.kanakku.data

import io.github.hisham1404.kanakku.data.db.SettingEntity
import io.github.hisham1404.kanakku.data.db.SettingsDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.UUID

/**
 * Settings as key and text pairs, stored in the encrypted database, with typed accessors for the
 * ones the ledger reads (decision 12). Nothing is prefilled: your names and UPI IDs are empty until
 * you add them.
 *
 * It also keeps the request for a ledger rebuild (decision 3). Each request is a new random token,
 * so a rebuild clears only the request it answered: one made while it ran stays, and is answered
 * by the next rebuild.
 *
 * @param inTransaction runs a block in one database transaction: everything in it is saved, or
 *   nothing is. In the app this is Room's withWriteTransaction.
 * @param queueRebuildWork queues the background work that answers rebuild requests. In the app
 *   this queues RebuildWorker.
 */
class SettingsRepository(
    private val dao: SettingsDao,
    private val inTransaction: suspend (suspend () -> Unit) -> Unit,
    private val queueRebuildWork: () -> Unit = {},
) {
    /** The value for [key] as it changes, or null while it is not set. */
    fun observe(key: String): Flow<String?> = dao.observe(key)

    /** The value for [key] now, or null when it is not set. */
    suspend fun get(key: String): String? = dao.get(key)

    /** Saves [value] for [key], replacing any earlier value. */
    suspend fun put(key: String, value: String) = dao.put(SettingEntity(key, value))

    /** Removes the value for [key], so it reads as not set. */
    suspend fun remove(key: String) = dao.remove(key)

    /**
     * The ways your own name appears in bank messages, such as "Rohan Mehra" and "R Mehra". Money
     * to or from one of them is a transfer between your own accounts.
     */
    suspend fun selfNames(): List<String> = readList(KEY_SELF_NAMES)

    /** Saves your names. A change queues a ledger rebuild, as it can change past kinds (decision 3). */
    suspend fun setSelfNames(names: List<String>) = saveList(KEY_SELF_NAMES, names)

    /** Your own UPI IDs, such as rohan.mehra@okexample. */
    suspend fun ownUpiIds(): List<String> = readList(KEY_OWN_UPI_IDS)

    /** Saves your UPI IDs. A change queues a ledger rebuild, as for [setSelfNames]. */
    suspend fun setOwnUpiIds(upiIds: List<String>) = saveList(KEY_OWN_UPI_IDS, upiIds)

    /** Whether cash withdrawals count as spending, as it changes. On until you turn it off. */
    fun observeCountCashWithdrawals(): Flow<Boolean> = dao.observe(KEY_COUNT_CASH).map(::readSwitch)

    /** Whether cash withdrawals count as spending now. */
    suspend fun countCashWithdrawals(): Boolean = readSwitch(get(KEY_COUNT_CASH))

    /** Turns counting cash withdrawals as spending on or off. Turn it off when you log cash spends one by one. */
    suspend fun setCountCashWithdrawals(count: Boolean) = put(KEY_COUNT_CASH, count.toString())

    /**
     * The first day that is not history, or null before the first scan. Rows dated before it come
     * in without asking for review (decision 8).
     */
    suspend fun historyStart(): LocalDate? = get(KEY_HISTORY_START)?.let(LocalDate::parse)

    /** Saves [day] as the first day that is not history, unless one is saved already: it is set once, at the first scan. */
    suspend fun setHistoryStartIfUnset(day: LocalDate) {
        if (get(KEY_HISTORY_START) == null) put(KEY_HISTORY_START, day.toString())
    }

    /** True when something changed that the whole ledger must be worked out again for (decision 3). */
    suspend fun isLedgerRebuildNeeded(): Boolean = ledgerRebuildRequest() != null

    /** The rebuild request waiting now, a token, or null when there is none. */
    suspend fun ledgerRebuildRequest(): String? = get(KEY_LEDGER_REBUILD)

    /**
     * Saves [change] and a ledger rebuild request together, in one database transaction, then
     * queues the work that runs the rebuild (decision 3). It is for a change saved on its own that
     * the whole ledger must be worked out again for: your names or UPI IDs, an account, the end of
     * a full inbox scan, and (slice 3) a restore. If either write fails, neither is saved and this
     * throws, so a change is never left without its rebuild.
     */
    suspend fun saveWithRebuild(change: suspend () -> Unit) {
        inTransaction {
            change()
            markLedgerRebuildNeeded()
        }
        // Only once both are saved, or the work could look before the request is there.
        queueLedgerRebuild()
    }

    /**
     * Asks for a ledger rebuild without queueing the work, for a change inside a database
     * transaction: queue it with [queueLedgerRebuild] once the transaction is saved, or the work
     * could look before the request is there. Each call writes a new token.
     */
    suspend fun markLedgerRebuildNeeded() = put(KEY_LEDGER_REBUILD, UUID.randomUUID().toString())

    /** Queues the work that answers rebuild requests. That work does nothing when no request waits. */
    fun queueLedgerRebuild() = queueRebuildWork()

    /** Clears the rebuild request [answered], unless a newer request replaced it while the rebuild ran. */
    suspend fun clearLedgerRebuildRequest(answered: String) {
        if (get(KEY_LEDGER_REBUILD) == answered) remove(KEY_LEDGER_REBUILD)
    }

    private suspend fun readList(key: String): List<String> =
        get(key)?.let { Json.decodeFromString(STRINGS, it) }.orEmpty()

    /** Saves [values], trimmed, without blanks or repeats, together with a rebuild request when that changes them. */
    private suspend fun saveList(key: String, values: List<String>) {
        val cleaned = values.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned == readList(key)) return
        saveWithRebuild { put(key, Json.encodeToString(STRINGS, cleaned)) }
    }

    /** A switch that is on until it is set to "false". */
    private fun readSwitch(value: String?): Boolean = value != "false"

    companion object {
        /** Setting: your names, as a JSON list of text. */
        const val KEY_SELF_NAMES = "you.names"

        /** Setting: your UPI IDs, as a JSON list of text. */
        const val KEY_OWN_UPI_IDS = "you.upi_ids"

        /** Setting: "false" when cash withdrawals do not count as spending. */
        const val KEY_COUNT_CASH = "spending.count_cash_withdrawals"

        /** Setting: the first day that is not history, as ISO text such as "2026-10-01". */
        const val KEY_HISTORY_START = "ledger.history_start"

        /** Setting: present while the ledger waits for a rebuild. Its value is the request's token. */
        const val KEY_LEDGER_REBUILD = "ledger.rebuild_needed"

        /** How a list of text is written as JSON. */
        private val STRINGS = ListSerializer(String.serializer())
    }
}

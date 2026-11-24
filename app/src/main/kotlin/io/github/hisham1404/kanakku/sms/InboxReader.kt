package io.github.hisham1404.kanakku.sms

import android.content.ContentResolver
import android.provider.Telephony
import android.provider.Telephony.TextBasedSmsColumns
import io.github.hisham1404.kanakku.data.IncomingSms
import io.github.hisham1404.kanakku.data.RawMessageGate
import io.github.hisham1404.kanakku.data.db.MessageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads SMS from the phone's inbox. Needs the READ_SMS permission.
 *
 * Android keeps SMS in a database that belongs to the system. Apps read it through a
 * ContentResolver, by querying a content URI much like a table. The answer is a Cursor, which steps
 * through the rows one at a time and must be closed afterwards; `use` closes it, even on an error.
 */
class InboxReader(private val resolver: ContentResolver) {
    /**
     * Reads the inbox's SMS received at or after [since] (epoch milliseconds), or every one when
     * [since] is null, oldest first, and hands them to [onPage] [pageSize] rows at a time. It waits
     * while each page is saved before reading on, so a big inbox is never held in memory at once.
     *
     * A page holds the messages from its rows that Kanakku may keep ([RawMessageGate.mayKeepSender]);
     * the text of any other message, such as one from a person, is never read. An empty inbox gives
     * no page. Runs on the thread pool for disk and other blocking work.
     *
     * Throws IllegalStateException when the inbox cannot be read at all, so the scan does not count
     * as finished and is tried again.
     */
    suspend fun readPages(since: Long?, pageSize: Int, onPage: suspend (InboxPage) -> Unit): Unit = withContext(Dispatchers.IO) {
        require(pageSize > 0) { "A page needs at least one row" }
        val columns = arrayOf(
            TextBasedSmsColumns.ADDRESS,
            TextBasedSmsColumns.BODY,
            TextBasedSmsColumns.DATE,
            TextBasedSmsColumns.DATE_SENT,
            TextBasedSmsColumns.SUBSCRIPTION_ID,
        )
        // "?" is filled in from the arguments, so the time is never pasted into the SQL text.
        val selection = if (since != null) "${TextBasedSmsColumns.DATE} >= ?" else null
        val selectionArgs = if (since != null) arrayOf(since.toString()) else null
        val sortOrder = "${TextBasedSmsColumns.DATE} ASC"

        // query returns null when the inbox cannot be read at all.
        val cursor = resolver.query(Telephony.Sms.Inbox.CONTENT_URI, columns, selection, selectionArgs, sortOrder)
            ?: error("The SMS inbox could not be read")
        cursor.use { rows ->
            val total = rows.count
            val address = rows.getColumnIndexOrThrow(TextBasedSmsColumns.ADDRESS)
            val body = rows.getColumnIndexOrThrow(TextBasedSmsColumns.BODY)
            val date = rows.getColumnIndexOrThrow(TextBasedSmsColumns.DATE)
            val dateSent = rows.getColumnIndexOrThrow(TextBasedSmsColumns.DATE_SENT)
            val subId = rows.getColumnIndexOrThrow(TextBasedSmsColumns.SUBSCRIPTION_ID)

            var read = 0
            val kept = mutableListOf<IncomingSms>()
            while (rows.moveToNext()) {
                read++
                val sender = rows.getString(address)?.trim()
                if (!sender.isNullOrEmpty() && RawMessageGate.mayKeepSender(sender)) {
                    kept += IncomingSms(
                        sender = sender,
                        body = rows.getString(body).orEmpty(),
                        receivedAt = rows.getLong(date),
                        // 0 when the inbox has no SMS centre stamp; stored as null.
                        sentAt = rows.getLong(dateSent),
                        subId = if (rows.isNull(subId)) null else rows.getInt(subId),
                        source = MessageSource.INBOX_SCAN,
                    )
                }
                if (read % pageSize == 0) {
                    onPage(InboxPage(kept.toList(), read = read, total = total))
                    kept.clear()
                }
            }
            // The last, shorter page.
            if (read % pageSize != 0) onPage(InboxPage(kept.toList(), read = read, total = total))
        }
    }
}

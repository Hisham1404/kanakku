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
     * The inbox's SMS from Kanakku's bank and card senders, received at or after [since] (epoch
     * milliseconds), or every one when [since] is null, oldest first. Messages from other senders,
     * and from the bank headers that send only OTPs, are skipped as they are read, so their text is
     * never kept ([RawMessageGate.keepsSender]). Runs on the thread pool for disk and other blocking work.
     */
    suspend fun readBankMessages(since: Long?): List<IncomingSms> = withContext(Dispatchers.IO) {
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

        val messages = mutableListOf<IncomingSms>()
        // query returns null when the inbox cannot be read at all.
        resolver.query(Telephony.Sms.Inbox.CONTENT_URI, columns, selection, selectionArgs, sortOrder)?.use { rows ->
            val address = rows.getColumnIndexOrThrow(TextBasedSmsColumns.ADDRESS)
            val body = rows.getColumnIndexOrThrow(TextBasedSmsColumns.BODY)
            val date = rows.getColumnIndexOrThrow(TextBasedSmsColumns.DATE)
            val dateSent = rows.getColumnIndexOrThrow(TextBasedSmsColumns.DATE_SENT)
            val subId = rows.getColumnIndexOrThrow(TextBasedSmsColumns.SUBSCRIPTION_ID)
            while (rows.moveToNext()) {
                val sender = rows.getString(address)?.trim()
                if (sender.isNullOrEmpty() || !RawMessageGate.keepsSender(sender)) continue
                messages += IncomingSms(
                    sender = sender,
                    body = rows.getString(body).orEmpty(),
                    receivedAt = rows.getLong(date),
                    // 0 when the inbox has no SMS centre stamp; stored as null.
                    sentAt = rows.getLong(dateSent),
                    subId = if (rows.isNull(subId)) null else rows.getInt(subId),
                    source = MessageSource.INBOX_SCAN,
                )
            }
        }
        messages
    }
}

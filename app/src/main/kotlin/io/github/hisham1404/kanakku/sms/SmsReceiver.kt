package io.github.hisham1404.kanakku.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import android.util.Log
import io.github.hisham1404.kanakku.AppContainer
import io.github.hisham1404.kanakku.appContainer
import io.github.hisham1404.kanakku.data.IncomingSms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Catches bank and card SMS the moment they arrive, even while the app is closed.
 *
 * A BroadcastReceiver is a small component that Android wakes when something happens on the
 * phone; the manifest registers this one for new SMS, and only the system may send it that
 * broadcast. onReceive runs on the main thread and must return fast, so it only joins the parts
 * and drops what Kanakku does not keep (RawMessageGate: OTPs, and messages from people or that
 * say nothing about money in an account). Saving runs in a coroutine after goAsync(), which
 * tells Android the receiver is still busy and returns a PendingResult to finish when done.
 * Android allows about 10 seconds for that; this receiver gives up after
 * [SAVE_BUDGET_MS] and leaves the message to a catch-up scan of the inbox, so it is not lost.
 *
 * The parse worker gets only the new row's id, never the SMS text.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val container = context.appContainer

        val messages = try {
            messagesToStore(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not read a new SMS (${e.javaClass.simpleName}); a catch-up scan will look for it")
            container.smsSync.catchUpSoon()
            return
        }
        // Most SMS are from people, or say nothing about money in an account. They, and OTPs, stop
        // here, before the database is opened (RawMessageGate).
        if (messages.isEmpty()) return

        val pendingResult = goAsync()
        container.appScope.launch {
            try {
                // The save runs in its own coroutine (async), on the thread pool for disk and other
                // blocking work. A coroutine timeout cannot interrupt a blocking call, such as the
                // first unwrapping of the database key, so this waits for the save with a timeout
                // instead of putting one inside it. Either way, finish() below runs in time.
                val saving = async(Dispatchers.IO) { storeAndQueue(container, messages) }
                val stored = withTimeoutOrNull(SAVE_BUDGET_MS) { saving.await() } ?: false
                if (!stored) {
                    Log.w(TAG, "A new SMS was not stored in time; a catch-up scan will pick it up")
                    container.smsSync.catchUpSoon()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    /** The messages in this broadcast that Kanakku keeps, with their parts joined. */
    private fun messagesToStore(intent: Intent): List<IncomingSms> {
        val receivedAt = System.currentTimeMillis()
        // One SmsMessage per part of the SMS. The array, or a part in it, is null when the phone could not decode it.
        val pdus: Array<SmsMessage?>? = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        val parts = pdus.orEmpty().filterNotNull().map { pdu ->
            SmsPart(sender = pdu.displayOriginatingAddress, body = pdu.displayMessageBody, sentAt = pdu.timestampMillis)
        }
        // The SIM it arrived on. INVALID_SUBSCRIPTION_ID (-1) when unknown, which is stored as null.
        val subId = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, SubscriptionManager.INVALID_SUBSCRIPTION_ID)
        return SmsParts.toStore(parts, receivedAt, subId)
    }

    /**
     * Stores each message and queues its parse. True when every message was handled; false when
     * something failed, which the caller answers with a catch-up scan.
     */
    private suspend fun storeAndQueue(container: AppContainer, messages: List<IncomingSms>): Boolean = try {
        for (sms in messages) {
            // null: dropped, or already stored because an inbox scan got there first.
            val rowId = container.rawMessages.save(sms) ?: continue
            container.parseQueue.enqueueNew(rowId)
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The class name only, never the message, which could quote the SMS.
        Log.w(TAG, "Could not store a new SMS: ${e.javaClass.simpleName}")
        false
    }

    private companion object {
        const val TAG = "SmsReceiver"

        /** How long the receiver waits for the save before it lets go. Android's limit is 10 seconds. */
        const val SAVE_BUDGET_MS = 5_000L
    }
}
